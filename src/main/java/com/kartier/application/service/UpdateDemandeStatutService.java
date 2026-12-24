package com.kartier.application.service;

import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        Demande existing = loadDemandePort.findById(command.demandeId())
            .orElseThrow(() -> new IllegalArgumentException("Demande introuvable"));

        Demande updated = Demande.builder()
            .id(existing.getId())
            .clientId(existing.getClientId())
            .clientNom(existing.getClientNom())
            .prestataireId(existing.getPrestataireId())
            .prestataireNom(existing.getPrestataireNom())
            .categorie(existing.getCategorie())
            .titre(existing.getTitre())
            .description(existing.getDescription())
            .adresse(existing.getAdresse())
            .latitude(existing.getLatitude())
            .longitude(existing.getLongitude())
            .statut(command.nouveauStatut())
            .createdAt(existing.getCreatedAt())
            .build();

        Demande saved = saveDemandePort.save(updated);

        // Notifier le client du changement de statut
        if (existing.getClientId() != null) {
            String titre = statutToTitre(command.nouveauStatut());
            String message = titre + " : " + existing.getTitre();
            notificationPort.send(new Notification(existing.getClientId(), titre, message));
        }

        return saved;
    }

    private String statutToTitre(StatutDemande statut) {
        return switch (statut) {
            case EN_COURS -> "Demande acceptée";
            case ANNULEE  -> "Demande refusée";
            case TERMINEE -> "Demande terminée";
            default       -> "Demande mise à jour";
        };
    }
}
