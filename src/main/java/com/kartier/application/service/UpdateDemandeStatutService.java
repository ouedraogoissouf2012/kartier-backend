package com.kartier.application.service;

import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changement de statut d'une demande par l'un de ses participants (#21). Les règles (qui peut faire quoi,
 * depuis quel statut) appartiennent au domaine : {@link Demande#changerStatut}. Ici : charger, appliquer,
 * enregistrer, puis prévenir l'autre partie.
 */
@Service
@Transactional
public class UpdateDemandeStatutService implements UpdateDemandeStatutUseCase {

    private final LoadDemandePort loadDemandePort;
    private final SaveDemandePort saveDemandePort;
    private final NotificationPort notificationPort;

    public UpdateDemandeStatutService(LoadDemandePort loadDemandePort,
                                      SaveDemandePort saveDemandePort,
                                      NotificationPort notificationPort) {
        this.loadDemandePort = loadDemandePort;
        this.saveDemandePort = saveDemandePort;
        this.notificationPort = notificationPort;
    }

    @Override
    public Demande execute(Command command) {
        Demande existante = loadDemandePort.findById(command.demandeId())
            .orElseThrow(() -> new IllegalArgumentException("Demande introuvable"));

        Demande modifiee = existante.changerStatut(command.userId(), command.nouveauStatut());
        Demande saved = saveDemandePort.save(modifiee);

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
