package com.kartier.application.service;

import com.kartier.application.port.in.DeciderCertificationUseCase;
import com.kartier.application.port.out.LoadCertificationPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveCertificationPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.exception.CertificationIntrouvableException;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.User;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.StatutCertification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Prise en revue ou décision d'un administrateur sur une demande de badge (#38). Les règles (transitions possibles,
 * motif obligatoire d'un refus) sont dans le domaine ({@link Certification#appliquerDecisionAdmin}) ; ici : vérifier
 * l'administrateur en base (le rôle du jeton ne suffit pas, #29), enregistrer avec sa ligne d'historique, marquer le
 * compte vérifié si le badge est attribué, notifier le prestataire.
 *
 * <p>L'attribution du badge marque le compte « vérifié » ({@link User#marquerVerifie()}) : c'est ce que la métrique
 * VERIFICATION du Trust Score (#6) mesurait jusqu'ici par un interrupteur manuel d'administration, sans procédure
 * derrière lui. Le badge devient donc la procédure, et le Trust Score en hérite sans changer de source. Aucune
 * notification n'est envoyée pour une prise en revue : ce n'est pas une décision, et la prévenir ferait du bruit.
 */
@Service
@Transactional
public class DeciderCertificationService implements DeciderCertificationUseCase {

    private final LoadUserPort loadUserPort;
    private final UpdateUserPort updateUserPort;
    private final LoadCertificationPort loadCertificationPort;
    private final SaveCertificationPort saveCertificationPort;
    private final NotificationPort notificationPort;
    private final Clock horloge;

    public DeciderCertificationService(LoadUserPort loadUserPort, UpdateUserPort updateUserPort,
                                       LoadCertificationPort loadCertificationPort,
                                       SaveCertificationPort saveCertificationPort, NotificationPort notificationPort,
                                       Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.updateUserPort = updateUserPort;
        this.loadCertificationPort = loadCertificationPort;
        this.saveCertificationPort = saveCertificationPort;
        this.notificationPort = notificationPort;
        this.horloge = horloge;
    }

    @Override
    public Certification execute(Command command) {
        loadUserPort.findById(command.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesCertificationRefuseException::reserveAuxAdministrateurs);
        Certification actuelle = loadCertificationPort.findByPrestataireId(command.prestataireId())
            .orElseThrow(CertificationIntrouvableException::new);

        Certification apres = actuelle.appliquerDecisionAdmin(command.cible(), command.adminId(), command.motif(),
            LocalDateTime.now(horloge));
        Certification enregistree = saveCertificationPort.enregistrer(actuelle, apres);

        if (enregistree.porteLeBadge()) {
            marquerLeComptePrestataireVerifie(enregistree);
        }
        notification(enregistree).ifPresent(notificationPort::send);
        return enregistree;
    }

    /**
     * Le compte du prestataire est relu puis marqué vérifié. Un compte introuvable à cet instant n'annule pas la
     * décision : la clé étrangère du dossier garantit qu'il existe, et une suppression concurrente ne doit pas faire
     * échouer une décision déjà prise.
     */
    private void marquerLeComptePrestataireVerifie(Certification certifiee) {
        loadUserPort.findById(certifiee.getPrestataireId())
            .map(User::marquerVerifie)
            .ifPresent(updateUserPort::update);
    }

    /** Une décision se notifie ; une prise en revue, non. */
    private static Optional<Notification> notification(Certification certification) {
        if (certification.getStatut() == StatutCertification.CERTIFIEE) {
            return Optional.of(new Notification(certification.getPrestataireId(), "Badge Artisan Certifié Kartier",
                "Félicitations : votre badge « Artisan Certifié Kartier » vous est attribué. Il apparaît désormais "
                    + "sur votre profil."));
        }
        if (certification.getStatut() == StatutCertification.REFUSEE) {
            return Optional.of(new Notification(certification.getPrestataireId(), "Demande de badge refusée",
                "Votre demande de badge a été refusée. Motif : " + certification.getMotifRefus()
                    + ". Vous pourrez en déposer une nouvelle dans "
                    + Certification.DELAI_NOUVELLE_DEMANDE.toDays() + " jours."));
        }
        return Optional.empty();
    }
}
