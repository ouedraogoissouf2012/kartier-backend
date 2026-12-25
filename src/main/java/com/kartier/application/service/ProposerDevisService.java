package com.kartier.application.service;

import com.kartier.application.port.in.ProposerDevisUseCase;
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
import java.util.Optional;

/**
 * Proposition d'un devis par le prestataire d'une demande (#49). Les règles (qui propose, sur quelle demande, quel
 * montant, quand un devis est remplaçable) appartiennent au domaine : {@link Devis#proposer}, {@link Devis#remplacer}.
 * Ici : charger, tout contrôler avant la première écriture, remplacer le devis en attente, enregistrer, prévenir
 * le client.
 */
@Service
@Transactional
public class ProposerDevisService implements ProposerDevisUseCase {

    private final LoadDemandePort loadDemandePort;
    private final LoadDevisPort loadDevisPort;
    private final SaveDevisPort saveDevisPort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public ProposerDevisService(LoadDemandePort loadDemandePort, LoadDevisPort loadDevisPort, SaveDevisPort saveDevisPort,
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
        Demande demande = loadDemandePort.findById(command.demandeId())
            .orElseThrow(AccesDevisRefuseException::demandeInaccessible);

        Devis nouveau = Devis.proposer(demande, command.userId(), command.montantXof(), command.description(), maintenant);
        Optional<Devis> remplace = loadDevisPort.findActifByDemandeId(demande.getId())
            .map(actif -> actif.remplacer(maintenant));

        // Les écritures échouent (ConflitDevisException) si une autre requête a clos ou ajouté un devis entre-temps.
        remplace.ifPresent(saveDevisPort::cloturer);
        Devis enregistre = saveDevisPort.ajouter(nouveau);

        notificationPort.send(notificationAuClient(demande, enregistre, remplace.isPresent()));
        return enregistre;
    }

    private static Notification notificationAuClient(Demande demande, Devis devis, boolean remplacement) {
        if (remplacement) {
            return new Notification(demande.getClientId(), "Devis modifié",
                "Le prestataire a remplacé son devis par un nouveau de " + devis.libelleMontant()
                    + " pour : " + demande.getTitre());
        }
        return new Notification(demande.getClientId(), "Nouveau devis",
            "Devis de " + devis.libelleMontant() + " proposé pour : " + demande.getTitre());
    }
}
