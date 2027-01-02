package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.CanalNotificationPort.Envoye;
import com.kartier.application.port.out.CanalNotificationPort.Indisponible;
import com.kartier.application.port.out.CanalNotificationPort.ResultatEnvoi;
import com.kartier.application.port.out.LoadEscaladeNotificationPort;
import com.kartier.application.port.out.PreferencesNotificationPort;
import com.kartier.application.port.out.TracerEnvoiNotificationPort;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.EtatEscalade;
import com.kartier.domain.model.notification.MessageANotifier;
import com.kartier.domain.model.notification.PreferencesNotification;
import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.EnvoiNotificationJpaRepository;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Persistance de la cascade des notifications (#39).
 *
 * <p>{@link #reserver} laisse la base arbitrer les instances concurrentes : l'insertion de la ligne (notification,
 * canal) se fait en une instruction qui ne fait rien si la ligne existe déjà, et c'est le nombre de lignes insérées
 * qui dit laquelle des deux instances s'en charge. Aucune lecture préalable ne pourrait en dire autant — entre la
 * lecture et l'insertion, l'autre instance a le temps d'insérer.
 */
@Component
@RequiredArgsConstructor
public class EscaladeNotificationPersistenceAdapter implements LoadEscaladeNotificationPort,
    TracerEnvoiNotificationPort {

    private final NotificationJpaRepository notifications;
    private final EnvoiNotificationJpaRepository envois;
    private final PreferencesNotificationPort preferences;

    @Override
    public List<UUID> aEscalader(LocalDateTime maintenant, int limite) {
        return notifications.findAEscalader(maintenant, maintenant.minus(CanalNotification.FENETRE_D_ESCALADE),
            CanalNotification.escalades().size(), Limit.of(limite));
    }

    @Override
    public Optional<EtatEscalade> etat(UUID notificationId) {
        return notifications.findById(notificationId).map(notification -> new EtatEscalade(
            notification.getId(),
            notification.getUserId(),
            notification.getCreatedAt(),
            notification.getLueLe(),
            canauxTentes(notificationId),
            preferences.findByUtilisateurId(notification.getUserId())
                .orElseGet(() -> PreferencesNotification.parDefaut(notification.getUserId()))));
    }

    @Override
    public Optional<MessageANotifier> message(UUID notificationId) {
        return notifications.findById(notificationId).map(EscaladeNotificationPersistenceAdapter::toMessage);
    }

    @Override
    public boolean reserver(UUID notificationId, CanalNotification canal, LocalDateTime le) {
        // Une seule instruction, sans exception à rattraper : voir EnvoiNotificationJpaRepository#reserver.
        return envois.reserver(notificationId, canal.name(), le) == 1;
    }

    @Override
    public void noterIssue(UUID notificationId, CanalNotification canal, ResultatEnvoi resultat) {
        String issue = switch (resultat) {
            case Envoye ignore -> "ENVOYE";
            case Indisponible ignore -> "INDISPONIBLE";
        };
        String detail = switch (resultat) {
            case Envoye envoye -> envoye.reference();
            case Indisponible indisponible -> indisponible.raison();
        };
        envois.noterIssue(notificationId, canal, issue, borne(detail));
    }

    private Set<CanalNotification> canauxTentes(UUID notificationId) {
        EnumSet<CanalNotification> tentes = EnumSet.noneOf(CanalNotification.class);
        tentes.addAll(envois.canauxTentes(notificationId));
        return tentes;
    }

    /** La colonne {@code detail} fait 300 caractères (V29) : un message de fournisseur plus long y est tronqué. */
    private static String borne(String detail) {
        if (detail == null) {
            return null;
        }
        return detail.length() <= 300 ? detail : detail.substring(0, 300);
    }

    private static MessageANotifier toMessage(NotificationEntity e) {
        return new MessageANotifier(e.getId(), e.getUserId(), e.getTitre(), e.getMessage());
    }
}
