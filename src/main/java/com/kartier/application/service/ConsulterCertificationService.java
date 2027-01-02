package com.kartier.application.service;

import com.kartier.application.port.in.ConsulterCertificationUseCase;
import com.kartier.application.port.out.LoadCertificationPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.exception.CertificationIntrouvableException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.DossierCertification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lecture d'un dossier de badge par un administrateur (#38) : l'état courant et l'historique complet des actions, de
 * la plus ancienne à la plus récente. C'est là que se lit le critère « historique des décisions admin » de l'issue.
 */
@Service
@Transactional(readOnly = true)
public class ConsulterCertificationService implements ConsulterCertificationUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadCertificationPort loadCertificationPort;

    public ConsulterCertificationService(LoadUserPort loadUserPort, LoadCertificationPort loadCertificationPort) {
        this.loadUserPort = loadUserPort;
        this.loadCertificationPort = loadCertificationPort;
    }

    @Override
    public DossierCertification execute(Query query) {
        loadUserPort.findById(query.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesCertificationRefuseException::reserveAuxAdministrateurs);

        Certification certification = loadCertificationPort.findByPrestataireId(query.prestataireId())
            .orElseThrow(CertificationIntrouvableException::new);
        return new DossierCertification(certification, loadCertificationPort.findHistorique(query.prestataireId()));
    }
}
