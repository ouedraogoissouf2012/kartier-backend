package com.kartier.application.service;

import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class UpdateDemandeStatutService implements UpdateDemandeStatutUseCase {

    private final LoadDemandePort loadDemandePort;
    private final SaveDemandePort saveDemandePort;
    private final NotificationJpaRepository notificationRepository;

    public UpdateDemandeStatutService(LoadDemandePort loadDemandePort,
                                      SaveDemandePort saveDemandePort,
                                      NotificationJpaRepository notificationRepository) {
        this.loadDemandePort = loadDemandePort;
        this.saveDemandePort = saveDemandePort;
        this.notificationRepository = notificationRepository;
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
            notificationRepository.save(NotificationEntity.builder()
                .userId(existing.getClientId())
                .titre(titre)
                .message(message)
                .build());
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
