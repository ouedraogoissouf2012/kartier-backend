package com.kartier.application.service;

import com.kartier.application.port.in.EscaladerNotificationUseCase;
import com.kartier.application.port.out.CanalNotificationPort;
import com.kartier.application.port.out.CanalNotificationPort.Envoye;
import com.kartier.application.port.out.CanalNotificationPort.Indisponible;
import com.kartier.application.port.out.CanalNotificationPort.ResultatEnvoi;
import com.kartier.application.port.out.LoadEscaladeNotificationPort;
import com.kartier.application.port.out.TracerEnvoiNotificationPort;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.EscaladeNotification;
import com.kartier.domain.model.notification.EtatEscalade;
import com.kartier.domain.model.notification.MessageANotifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Monte d'un barreau la cascade d'une notification (#39). La règle — quel canal vient ensuite, et s'il vient — est
 * dans le domaine ({@link EscaladeNotification}) ; ici : réserver la tentative, interroger l'adapter du canal,
 * enregistrer l'issue.
 *
 * <p>Un seul barreau par appel : le suivant sera tenté au passage suivant de la planification, une fois son délai
 * écoulé. La réservation précède l'envoi, donc deux instances ne provoquent aucun doublon (voir
 * {@link TracerEnvoiNotificationPort}).
 *
 * <p>L'envoi lui-même n'est <strong>pas</strong> couvert par la transaction : un fournisseur externe ne se rembobine
 * pas. C'est pour cela que la cascade part de la planification et non du use case appelant — ce que le Javadoc de
 * {@code NotificationPort} annonçait pour cette issue.
 */
@Service
@Transactional
public class EscaladerNotificationService implements EscaladerNotificationUseCase {

    private final LoadEscaladeNotificationPort loadEscaladeNotificationPort;
    private final TracerEnvoiNotificationPort tracerEnvoiNotificationPort;
    private final Map<CanalNotification, CanalNotificationPort> canaux;
    private final Clock horloge;

    public EscaladerNotificationService(LoadEscaladeNotificationPort loadEscaladeNotificationPort,
                                        TracerEnvoiNotificationPort tracerEnvoiNotificationPort,
                                        List<CanalNotificationPort> canaux, Clock horloge) {
        this.loadEscaladeNotificationPort = loadEscaladeNotificationPort;
        this.tracerEnvoiNotificationPort = tracerEnvoiNotificationPort;
        this.canaux = parCanal(canaux);
        this.horloge = horloge;
    }

    /**
     * Un adapter par canal, et pas deux : deux adapters pour le même canal enverraient deux fois, ou l'un des deux
     * serait silencieusement ignoré. Le constater au démarrage plutôt qu'en production.
     */
    private static Map<CanalNotification, CanalNotificationPort> parCanal(List<CanalNotificationPort> adapters) {
        Map<CanalNotification, CanalNotificationPort> parCanal = new EnumMap<>(CanalNotification.class);
        for (CanalNotificationPort adapter : adapters) {
            CanalNotificationPort precedent = parCanal.put(adapter.canal(), adapter);
            if (precedent != null) {
                throw new IllegalStateException("Deux adapters pour le canal " + adapter.canal() + " : "
                    + precedent.getClass().getName() + " et " + adapter.getClass().getName());
            }
        }
        return parCanal;
    }

    @Override
    public Resultat execute(UUID notificationId) {
        Optional<EtatEscalade> etat = loadEscaladeNotificationPort.etat(notificationId);
        if (etat.isEmpty()) {
            return Resultat.rienAFaire();
        }
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Optional<CanalNotification> prochain = EscaladeNotification.prochainCanal(etat.get(), maintenant);
        if (prochain.isEmpty()) {
            return Resultat.rienAFaire();
        }

        CanalNotification canal = prochain.get();
        if (!tracerEnvoiNotificationPort.reserver(notificationId, canal, maintenant)) {
            // Une autre instance s'en charge : ne rien envoyer.
            return Resultat.rienAFaire();
        }

        ResultatEnvoi resultat = envoyer(notificationId, canal);
        tracerEnvoiNotificationPort.noterIssue(notificationId, canal, resultat);
        return switch (resultat) {
            case Envoye envoye -> new Resultat(prochain, true, envoye.reference());
            case Indisponible indisponible -> new Resultat(prochain, false, indisponible.raison());
        };
    }

    private ResultatEnvoi envoyer(UUID notificationId, CanalNotification canal) {
        CanalNotificationPort adapter = canaux.get(canal);
        if (adapter == null) {
            // Canal déclaré dans l'énumération mais sans adapter : la tentative est tout de même tracée, donc la
            // cascade monte au barreau suivant au lieu de s'arrêter ici.
            return new Indisponible("aucun adapter pour le canal " + canal.libelle());
        }
        Optional<MessageANotifier> message = loadEscaladeNotificationPort.message(notificationId);
        return message.<ResultatEnvoi>map(adapter::envoyer)
            .orElseGet(() -> new Indisponible("la notification n'existe plus"));
    }
}
