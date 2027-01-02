package com.kartier.application.service;

import com.kartier.application.port.in.DemanderCertificationUseCase;
import com.kartier.application.port.out.LoadCertificationPort;
import com.kartier.application.port.out.LoadDossierKycPort;
import com.kartier.application.port.out.LoadStatistiquesEvaluationsPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.SaveCertificationPort;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.DonneesEligibilite;
import com.kartier.domain.model.certification.Eligibilite;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Dépôt d'une demande de badge par un prestataire (#38). Les règles (état du dossier, délai après un refus, critères)
 * sont dans le domaine ({@link Certification#demander}) ; ici : vérifier le prestataire en base (le rôle du jeton ne
 * suffit pas, #29), rassembler les sources de l'éligibilité, enregistrer.
 *
 * <p>L'état du dossier est contrôlé <strong>avant</strong> de lire les sources de l'éligibilité : un prestataire déjà
 * certifié ou en cours d'examen reçoit le message qui le concerne, et non la liste de ses critères, sans deux
 * requêtes inutiles.
 */
@Service
@Transactional
public class DemanderCertificationService implements DemanderCertificationUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadCertificationPort loadCertificationPort;
    private final SaveCertificationPort saveCertificationPort;
    private final LoadDossierKycPort loadDossierKycPort;
    private final LoadStatistiquesEvaluationsPort loadStatistiquesEvaluationsPort;
    private final Clock horloge;

    public DemanderCertificationService(LoadUserPort loadUserPort, LoadCertificationPort loadCertificationPort,
                                        SaveCertificationPort saveCertificationPort,
                                        LoadDossierKycPort loadDossierKycPort,
                                        LoadStatistiquesEvaluationsPort loadStatistiquesEvaluationsPort, Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.loadCertificationPort = loadCertificationPort;
        this.saveCertificationPort = saveCertificationPort;
        this.loadDossierKycPort = loadDossierKycPort;
        this.loadStatistiquesEvaluationsPort = loadStatistiquesEvaluationsPort;
        this.horloge = horloge;
    }

    @Override
    public Certification execute(UUID prestataireId) {
        User prestataire = loadUserPort.findById(prestataireId)
            .filter(User::isPrestataire)
            .filter(User::isActif)
            .orElseThrow(AccesCertificationRefuseException::reserveAuxPrestataires);

        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Certification actuelle = loadCertificationPort.findByPrestataireId(prestataire.getId())
            .orElseGet(() -> Certification.nonDemandee(prestataire.getId()));
        actuelle.exigerDemandePossible(maintenant);

        StatutKyc statutKyc = loadDossierKycPort.findByPrestataireId(prestataire.getId())
            .map(DossierKyc::getStatut)
            .orElse(StatutKyc.NOT_SUBMITTED);
        Eligibilite eligibilite = Eligibilite.evaluer(DonneesEligibilite.de(statutKyc, prestataire.getCreatedAt(),
            loadStatistiquesEvaluationsPort.loadReveleesRecuesPar(prestataire.getId(), maintenant)), maintenant);

        return saveCertificationPort.enregistrer(actuelle, actuelle.demander(eligibilite, maintenant));
    }
}
