package com.kartier.application.service;

import com.kartier.application.port.in.RetirerLitigeUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveLitigePort;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.litige.Litige;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Retrait d'un litige par son auteur (#9). Les règles (l'auteur seul, au stade du signalement seulement) appartiennent
 * au domaine : {@link Litige#retirer}. Ici : charger, appliquer, enregistrer à condition que le litige n'ait pas
 * changé entre-temps, prévenir la partie mise en cause.
 */
@Service
@Transactional
public class RetirerLitigeService implements RetirerLitigeUseCase {

    private final LoadLitigePort loadLitigePort;
    private final LoadDemandePort loadDemandePort;
    private final SaveLitigePort saveLitigePort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public RetirerLitigeService(LoadLitigePort loadLitigePort, LoadDemandePort loadDemandePort,
                                SaveLitigePort saveLitigePort, NotificationPort notificationPort, Clock horloge) {
        this.loadLitigePort = loadLitigePort;
        this.loadDemandePort = loadDemandePort;
        this.saveLitigePort = saveLitigePort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public Litige execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Litige litige = loadLitigePort.findById(command.litigeId())
            .orElseThrow(AccesLitigeRefuseException::litigeInaccessible);
        Demande demande = loadDemandePort.findById(litige.getDemandeId())
            .orElseThrow(() -> new IllegalStateException("Litige " + litige.getId() + " sans demande : " + litige.getDemandeId()));

        Litige clos = saveLitigePort.enregistrer(litige, litige.retirer(demande, command.acteurId(), maintenant));

        clos.defendeurId(demande).ifPresent(defendeur -> notificationPort.send(new Notification(defendeur,
            "Litige retiré", "Le litige ouvert sur la demande « " + demande.getTitre() + " » a été retiré par son auteur.")));
        return clos;
    }
}
