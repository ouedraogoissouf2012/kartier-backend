package com.kartier.application.service;

import com.kartier.application.port.in.RefuserDevisUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadDevisPort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveDevisPort;
import com.kartier.domain.exception.AccesDevisRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.Notification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Refus d'un devis par le client de la demande (#49) : le devis est clos, le prestataire est prévenu et peut en
 * proposer un autre. Les règles appartiennent au domaine ({@link Devis#refuser}).
 */
@Service
@Transactional
public class RefuserDevisService implements RefuserDevisUseCase {

    private final LoadDemandePort loadDemandePort;
    private final LoadDevisPort loadDevisPort;
    private final SaveDevisPort saveDevisPort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public RefuserDevisService(LoadDemandePort loadDemandePort, LoadDevisPort loadDevisPort, SaveDevisPort saveDevisPort,
                               NotificationPort notificationPort, Clock horloge) {
        this.loadDemandePort = loadDemandePort;
        this.loadDevisPort = loadDevisPort;
        this.saveDevisPort = saveDevisPort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public Devis execute(Command command) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Devis devis = loadDevisPort.findById(command.devisId())
            .orElseThrow(AccesDevisRefuseException::devisInaccessible);
        Demande demande = loadDemandePort.findById(devis.getDemandeId())
            .orElseThrow(() -> new IllegalStateException(
                "Devis " + devis.getId() + " rattaché à une demande introuvable : " + devis.getDemandeId()));

        Devis refuse = saveDevisPort.cloturer(devis.refuser(demande, command.userId(), maintenant));

        notificationPort.send(new Notification(refuse.getPrestataireId(), "Devis refusé",
            "Votre devis de " + refuse.libelleMontant() + " a été refusé pour : " + demande.getTitre()));
        return refuse;
    }
}
