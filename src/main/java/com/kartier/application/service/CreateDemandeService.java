package com.kartier.application.service;

import com.kartier.application.port.in.CreateDemandeUseCase;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CreateDemandeService implements CreateDemandeUseCase {

    private final SaveDemandePort saveDemandePort;
    private final NotificationJpaRepository notificationRepository;

    public CreateDemandeService(SaveDemandePort saveDemandePort,
                                NotificationJpaRepository notificationRepository) {
        this.saveDemandePort = saveDemandePort;
        this.notificationRepository = notificationRepository;
    }

    @Override
    public Demande execute(Command command) {
        Demande demande = Demande.builder()
            .clientId(command.clientId())
            .prestataireId(command.prestataireId())
            .categorie(command.categorie())
            .titre(command.titre())
            .description(command.description())
            .adresse(command.adresse())
            .latitude(command.latitude())
            .longitude(command.longitude())
            .statut(StatutDemande.OUVERTE)
            .build();

        Demande saved = saveDemandePort.save(demande);

        // Notifier le prestataire
        if (command.prestataireId() != null) {
            notificationRepository.save(NotificationEntity.builder()
                .userId(command.prestataireId())
                .titre("Nouvelle demande")
                .message("Vous avez reçu une nouvelle demande : " + command.titre())
                .build());
        }

        return saved;
    }
}
