package com.kartier.application.service;

import com.kartier.application.port.in.EscaladerLitigeUseCase;
import com.kartier.application.port.out.LoadAdministrateursPort;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveLitigePort;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.litige.ActeurLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Escalade d'un litige par l'une de ses parties (#9) : signalement → médiation → arbitrage. Les règles (qui, après quel
 * délai) appartiennent au domaine : {@link Litige#escalader}. Ici : charger, appliquer, enregistrer à condition que le
 * litige n'ait pas changé entre-temps, prévenir l'autre partie et les administrateurs, dont l'intervention est
 * désormais requise.
 */
@Service
@Transactional
public class EscaladerLitigeService implements EscaladerLitigeUseCase {

    private final LoadLitigePort loadLitigePort;
    private final LoadDemandePort loadDemandePort;
    private final SaveLitigePort saveLitigePort;
    private final LoadAdministrateursPort loadAdministrateursPort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public EscaladerLitigeService(LoadLitigePort loadLitigePort, LoadDemandePort loadDemandePort,
                                  SaveLitigePort saveLitigePort, LoadAdministrateursPort loadAdministrateursPort,
                                  NotificationPort notificationPort, Clock horloge) {
        this.loadLitigePort = loadLitigePort;
        this.loadDemandePort = loadDemandePort;
        this.saveLitigePort = saveLitigePort;
        this.loadAdministrateursPort = loadAdministrateursPort;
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

        Litige apres = saveLitigePort.enregistrer(litige, litige.escalader(demande, command.acteurId(), maintenant));

        // escalader a garanti que l'acteur est l'auteur ou la partie mise en cause.
        ActeurLitige acteur = litige.acteurDe(demande, command.acteurId()).orElseThrow();
        UUID autrePartie = acteur == ActeurLitige.AUTEUR ? apres.defendeurId(demande).orElse(null) : apres.getAuteurId();
        if (autrePartie != null) {
            notificationPort.send(notificationALAutrePartie(autrePartie, apres.getStatut(), demande));
        }
        for (UUID administrateur : loadAdministrateursPort.administrateursActifs()) {
            notificationPort.send(notificationAuxAdministrateurs(administrateur, apres, demande));
        }
        return apres;
    }

    private static Notification notificationALAutrePartie(UUID destinataire, StatutLitige etape, Demande demande) {
        return switch (etape) {
            case MEDIATION -> new Notification(destinataire, "Médiation demandée",
                "Un médiateur de Kartier est saisi du litige sur la demande « " + demande.getTitre() + " ».");
            case ARBITRATION -> new Notification(destinataire, "Arbitrage demandé",
                "Le litige sur la demande « " + demande.getTitre() + " » sera tranché par un administrateur de Kartier.");
            case OPEN, RESOLVED, CLOSED -> throw new IllegalStateException("Une escalade ne mène pas à " + etape);
        };
    }

    private static Notification notificationAuxAdministrateurs(UUID administrateur, Litige litige, Demande demande) {
        return switch (litige.getStatut()) {
            case MEDIATION -> new Notification(administrateur, "Litige à concilier",
                "Médiation demandée sur la demande « " + demande.getTitre() + " » (litige " + litige.getId() + ").");
            case ARBITRATION -> new Notification(administrateur, "Litige à trancher",
                "Arbitrage demandé sur la demande « " + demande.getTitre() + " » (litige " + litige.getId() + ").");
            case OPEN, RESOLVED, CLOSED -> throw new IllegalStateException("Une escalade ne mène pas à " + litige.getStatut());
        };
    }
}
