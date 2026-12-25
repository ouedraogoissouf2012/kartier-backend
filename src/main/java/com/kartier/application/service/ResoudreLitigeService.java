package com.kartier.application.service;

import com.kartier.application.port.in.ResoudreLitigeUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveLitigePort;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.LitigeIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.User;
import com.kartier.domain.model.litige.DecisionLitige;
import com.kartier.domain.model.litige.Litige;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Décision d'un administrateur sur un litige (#9). Les règles (en médiation ou en arbitrage seulement, décision
 * complète et motivée) appartiennent au domaine : {@link Litige#resoudre}. Ici : vérifier l'administrateur en base (le
 * rôle du jeton ne suffit pas, #29), appliquer, enregistrer à condition que le litige n'ait pas changé entre-temps,
 * prévenir les deux parties.
 */
@Service
@Transactional
public class ResoudreLitigeService implements ResoudreLitigeUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadLitigePort loadLitigePort;
    private final LoadDemandePort loadDemandePort;
    private final SaveLitigePort saveLitigePort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public ResoudreLitigeService(LoadUserPort loadUserPort, LoadLitigePort loadLitigePort, LoadDemandePort loadDemandePort,
                                 SaveLitigePort saveLitigePort, NotificationPort notificationPort, Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.loadLitigePort = loadLitigePort;
        this.loadDemandePort = loadDemandePort;
        this.saveLitigePort = saveLitigePort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public Litige execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        loadUserPort.findById(command.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesLitigeRefuseException::reserveAuxAdministrateurs);
        Litige litige = loadLitigePort.findById(command.litigeId()).orElseThrow(LitigeIntrouvableException::new);
        Demande demande = loadDemandePort.findById(litige.getDemandeId())
            .orElseThrow(() -> new IllegalStateException("Litige " + litige.getId() + " sans demande : " + litige.getDemandeId()));

        Litige tranche = saveLitigePort.enregistrer(litige, litige.resoudre(command.enFaveurDe(),
            command.partPrestatairePourcent(), command.motivation(), command.adminId(), maintenant));

        String message = "Décision sur le litige de la demande « " + demande.getTitre() + " » : "
            + libelle(tranche.getDecision().orElseThrow()) + ".";
        Set<UUID> parties = new LinkedHashSet<>();
        parties.add(demande.getClientId());
        parties.add(demande.getPrestataireId());
        parties.remove(null);
        for (UUID partie : parties) {
            notificationPort.send(new Notification(partie, "Litige tranché", message));
        }
        return tranche;
    }

    private static String libelle(DecisionLitige decision) {
        return switch (decision.enFaveurDe()) {
            case CLIENT -> "en faveur du client";
            case PRESTATAIRE -> "en faveur du prestataire";
            case PARTAGE -> "torts partagés, " + decision.partPrestatairePourcent() + " % pour le prestataire";
        };
    }
}
