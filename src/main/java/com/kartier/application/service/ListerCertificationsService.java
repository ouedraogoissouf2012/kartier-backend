package com.kartier.application.service;

import com.kartier.application.port.in.ListerCertificationsUseCase;
import com.kartier.application.port.out.LoadCertificationPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesCertificationRefuseException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * File d'examen des administrateurs (#38) : les dossiers de badge d'un statut, la demande la plus ancienne d'abord,
 * par pages (#32, ADR 0013).
 */
@Service
@Transactional(readOnly = true)
public class ListerCertificationsService implements ListerCertificationsUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadCertificationPort loadCertificationPort;

    public ListerCertificationsService(LoadUserPort loadUserPort, LoadCertificationPort loadCertificationPort) {
        this.loadUserPort = loadUserPort;
        this.loadCertificationPort = loadCertificationPort;
    }

    @Override
    public Tranche<Certification> execute(Query query) {
        loadUserPort.findById(query.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesCertificationRefuseException::reserveAuxAdministrateurs);
        if (query.statut() == null || !query.statut().estEnregistre()) {
            throw new IllegalArgumentException("Un dossier enregistré est DEMANDEE, EN_REVUE, CERTIFIEE ou REFUSEE : "
                + query.statut());
        }
        return loadCertificationPort.findByStatut(query.statut(), query.pagination());
    }
}
