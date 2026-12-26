package com.kartier.application.service;

import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.application.port.out.EffacerPositionSuiviPort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.PositionSuivi;
import com.kartier.domain.model.StatutDemande;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changement de statut d'une demande par l'un de ses participants (#21). Les règles (qui peut faire quoi,
 * depuis quel statut) appartiennent au domaine : {@link Demande#changerStatut}. Ici : charger en verrouillant,
 * appliquer, enregistrer, effacer la position du prestataire si le suivi s'arrête (#11), puis prévenir l'autre partie.
 *
 * <p>Le verrou sérialise ce changement avec une publication de position concurrente ({@code PublierPositionService}
 * verrouille la même demande) : la clôture voit la position déjà écrite et l'efface, ou la publication voit la demande
 * close et est refusée, sans dépendre de l'ordre dans lequel l'adapter JPA envoie ses écritures. Il sérialise aussi
 * deux changements de statut simultanés : le second voit le premier au lieu de l'écraser (client qui annule pendant
 * que le prestataire accepte).
 */
@Service
@Transactional
public class UpdateDemandeStatutService implements UpdateDemandeStatutUseCase {

    private final LockDemandePort lockDemandePort;
    private final SaveDemandePort saveDemandePort;
    private final NotificationPort notificationPort;
    private final EffacerPositionSuiviPort effacerPositionSuiviPort;

    public UpdateDemandeStatutService(LockDemandePort lockDemandePort,
                                      SaveDemandePort saveDemandePort,
                                      NotificationPort notificationPort,
                                      EffacerPositionSuiviPort effacerPositionSuiviPort) {
        this.lockDemandePort = lockDemandePort;
        this.saveDemandePort = saveDemandePort;
        this.notificationPort = notificationPort;
        this.effacerPositionSuiviPort = effacerPositionSuiviPort;
    }

    @Override
    public Demande execute(Command command) {
        // Demande inconnue : le même refus qu'une demande d'autrui (#28) ; un tiers ne distingue pas les deux cas
        // (anti-énumération, #22, ADR 0007).
        Demande existante = lockDemandePort.chargerEtVerrouiller(command.demandeId())
            .orElseThrow(AccesDemandeRefuseException::demandeInaccessible);

        Demande modifiee = existante.changerStatut(command.userId(), command.nouveauStatut());
        Demande saved = saveDemandePort.save(modifiee);
        if (!PositionSuivi.suiviActif(modifiee.getStatut())) {
            // Fin de l'intervention (ou demande qui n'y arrivera jamais) : la position n'a plus d'usage, elle part tout de suite.
            effacerPositionSuiviPort.effacer(existante.getId());
        }

        // changerStatut a garanti que l'appelant participe à la demande.
        ParticipantDemande acteur = existante.participant(command.userId()).orElseThrow();
        notifierLAutrePartie(existante, acteur, command.nouveauStatut());
        return saved;
    }

    private void notifierLAutrePartie(Demande demande, ParticipantDemande acteur, StatutDemande cible) {
        if (acteur == ParticipantDemande.PRESTATAIRE && demande.getClientId() != null) {
            String titre = titrePourLeClient(cible);
            notificationPort.send(new Notification(demande.getClientId(), titre, titre + " : " + demande.getTitre()));
        } else if (acteur == ParticipantDemande.CLIENT && demande.getPrestataireId() != null) {
            notificationPort.send(new Notification(demande.getPrestataireId(), "Demande annulée",
                "Demande annulée par le client : " + demande.getTitre()));
        }
    }

    /** Transitions qu'un prestataire peut effectuer (cf. {@link StatutDemande#autorisesVers}). */
    private static String titrePourLeClient(StatutDemande cible) {
        return switch (cible) {
            case EN_COURS -> "Demande acceptée";
            case ANNULEE -> "Demande refusée";
            case TERMINEE -> "Demande terminée";
            case OUVERTE -> throw new IllegalStateException("Aucune transition ne ramène une demande à OUVERTE");
        };
    }
}
