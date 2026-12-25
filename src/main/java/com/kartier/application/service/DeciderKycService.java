package com.kartier.application.service;

import com.kartier.application.port.in.DeciderKycUseCase;
import com.kartier.application.port.out.JournalAccesKycPort;
import com.kartier.application.port.out.LoadDossierKycPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveDossierKycPort;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.exception.DossierKycIntrouvableException;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.User;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Décision d'un administrateur sur une pièce d'identité en attente (#8). Les règles (qui décide, sur quel dossier,
 * motif obligatoire d'un refus) sont dans le domaine ({@link DossierKyc#decider}) ; ici : vérifier l'administrateur
 * en base (le rôle du jeton ne suffit pas, #29), enregistrer, notifier le prestataire, journaliser.
 *
 * <p>La décision ne modifie pas le compte : le statut « vérifié » (Trust Score) reste piloté à part jusqu'à #38.
 */
@Service
@Transactional
public class DeciderKycService implements DeciderKycUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadDossierKycPort loadDossierKycPort;
    private final SaveDossierKycPort saveDossierKycPort;
    private final NotificationPort notificationPort;
    private final JournalAccesKycPort journalAccesKycPort;
    private final Clock horloge;

    public DeciderKycService(LoadUserPort loadUserPort, LoadDossierKycPort loadDossierKycPort,
                             SaveDossierKycPort saveDossierKycPort, NotificationPort notificationPort,
                             JournalAccesKycPort journalAccesKycPort, Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.loadDossierKycPort = loadDossierKycPort;
        this.saveDossierKycPort = saveDossierKycPort;
        this.notificationPort = notificationPort;
        this.journalAccesKycPort = journalAccesKycPort;
        this.horloge = horloge;
    }

    @Override
    public DossierKyc execute(Command command) {
        loadUserPort.findById(command.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesKycRefuseException::reserveAuxAdministrateurs);
        DossierKyc actuel = loadDossierKycPort.findByPrestataireId(command.prestataireId())
            .orElseThrow(DossierKycIntrouvableException::new);

        DossierKyc decide = actuel.decider(command.decision(), command.adminId(), command.motif(), LocalDateTime.now(horloge));
        DossierKyc enregistre = saveDossierKycPort.enregistrer(actuel, decide);

        notificationPort.send(notificationAuPrestataire(enregistre));
        journalAccesKycPort.decisionPrise(command.adminId(), enregistre.getPrestataireId(), enregistre.getStatut());
        return enregistre;
    }

    private static Notification notificationAuPrestataire(DossierKyc dossier) {
        if (dossier.getStatut() == StatutKyc.APPROVED) {
            return new Notification(dossier.getPrestataireId(), "Identité vérifiée",
                "Votre pièce d'identité a été validée par l'équipe Kartier.");
        }
        return new Notification(dossier.getPrestataireId(), "Pièce d'identité refusée",
            "Votre pièce d'identité a été refusée. Motif : " + dossier.getMotifRefus()
                + ". Vous pouvez en soumettre une nouvelle.");
    }
}
