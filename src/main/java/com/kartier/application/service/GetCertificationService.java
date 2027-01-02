package com.kartier.application.service;

import com.kartier.application.port.in.GetCertificationUseCase;
import com.kartier.application.port.out.LoadCertificationPort;
import com.kartier.application.port.out.LoadDossierKycPort;
import com.kartier.application.port.out.LoadStatistiquesEvaluationsPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.DonneesEligibilite;
import com.kartier.domain.model.certification.Eligibilite;
import com.kartier.domain.model.certification.SituationCertification;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Le badge du prestataire connecté (#38) : son dossier, ou NON_DEMANDEE s'il n'a jamais demandé, et son éligibilité
 * critère par critère à l'instant de la lecture. L'éligibilité n'est jamais stockée : elle se recalcule, donc elle ne
 * périme pas.
 */
@Service
@Transactional(readOnly = true)
public class GetCertificationService implements GetCertificationUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadCertificationPort loadCertificationPort;
    private final LoadDossierKycPort loadDossierKycPort;
    private final LoadStatistiquesEvaluationsPort loadStatistiquesEvaluationsPort;
    private final Clock horloge;

    public GetCertificationService(LoadUserPort loadUserPort, LoadCertificationPort loadCertificationPort,
                                   LoadDossierKycPort loadDossierKycPort,
                                   LoadStatistiquesEvaluationsPort loadStatistiquesEvaluationsPort, Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.loadCertificationPort = loadCertificationPort;
        this.loadDossierKycPort = loadDossierKycPort;
        this.loadStatistiquesEvaluationsPort = loadStatistiquesEvaluationsPort;
        this.horloge = horloge;
    }

    @Override
    public SituationCertification execute(UUID prestataireId) {
        User prestataire = loadUserPort.findById(prestataireId)
            .filter(User::isPrestataire)
            .orElseThrow(AccesCertificationRefuseException::reserveAuxPrestataires);

        LocalDateTime maintenant = LocalDateTime.now(horloge);
        StatutKyc statutKyc = loadDossierKycPort.findByPrestataireId(prestataire.getId())
            .map(DossierKyc::getStatut)
            .orElse(StatutKyc.NOT_SUBMITTED);
        Eligibilite eligibilite = Eligibilite.evaluer(DonneesEligibilite.de(statutKyc, prestataire.getCreatedAt(),
            loadStatistiquesEvaluationsPort.loadReveleesRecuesPar(prestataire.getId(), maintenant)), maintenant);

        return new SituationCertification(loadCertificationPort.findByPrestataireId(prestataire.getId())
            .orElseGet(() -> Certification.nonDemandee(prestataire.getId())), eligibilite);
    }
}
