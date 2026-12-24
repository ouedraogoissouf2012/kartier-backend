package com.kartier.application.service;

import com.kartier.application.port.in.CreateDemandeUseCase;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CreateDemandeService implements CreateDemandeUseCase {

    private final SaveDemandePort saveDemandePort;
    private final NotificationPort notificationPort;

    public CreateDemandeService(SaveDemandePort saveDemandePort,
                                NotificationPort notificationPort) {
        this.saveDemandePort = saveDemandePort;
        this.notificationPort = notificationPort;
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
            notificationPort.send(new Notification(
                command.prestataireId(),
                "Nouvelle demande",
                "Vous avez reçu une nouvelle demande : " + command.titre()));
        }

        return saved;
    }
}
