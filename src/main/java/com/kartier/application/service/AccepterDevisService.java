package com.kartier.application.service;

import com.kartier.application.port.in.AccepterDevisUseCase;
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
 * Acceptation d'un devis par le client de la demande (#49) : le montant est figé, le prestataire est prévenu.
 * Les règles appartiennent au domaine ({@link Devis#accepter}) ; l'enregistrement échoue si le devis a été clos
 * entre-temps par une autre requête.
 */
@Service
@Transactional
public class AccepterDevisService implements AccepterDevisUseCase {

    private final LoadDemandePort loadDemandePort;
    private final LoadDevisPort loadDevisPort;
    private final SaveDevisPort saveDevisPort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public AccepterDevisService(LoadDemandePort loadDemandePort, LoadDevisPort loadDevisPort, SaveDevisPort saveDevisPort,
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

        Devis accepte = saveDevisPort.cloturer(devis.accepter(demande, command.userId(), maintenant));

        notificationPort.send(new Notification(accepte.getPrestataireId(), "Devis accepté",
            "Votre devis de " + accepte.libelleMontant() + " a été accepté pour : " + demande.getTitre()));
        return accepte;
    }
}
