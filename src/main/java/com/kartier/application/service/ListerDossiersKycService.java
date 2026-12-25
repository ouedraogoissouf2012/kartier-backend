package com.kartier.application.service;

import com.kartier.application.port.in.ListerDossiersKycUseCase;
import com.kartier.application.port.out.LoadDossierKycPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * File d'examen des administrateurs (#8) : les dossiers d'un statut, le plus ancien soumis d'abord. Sans pagination,
 * comme les autres listes de l'API (#32) : la file d'attente reste courte tant que les décisions suivent.
 */
@Service
@Transactional(readOnly = true)
public class ListerDossiersKycService implements ListerDossiersKycUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadDossierKycPort loadDossierKycPort;

    public ListerDossiersKycService(LoadUserPort loadUserPort, LoadDossierKycPort loadDossierKycPort) {
        this.loadUserPort = loadUserPort;
        this.loadDossierKycPort = loadDossierKycPort;
    }

    @Override
    public List<DossierKyc> execute(Query query) {
        loadUserPort.findById(query.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesKycRefuseException::reserveAuxAdministrateurs);
        if (query.statut() == null || query.statut() == StatutKyc.NOT_SUBMITTED) {
            throw new IllegalArgumentException("Un dossier enregistré est PENDING, APPROVED ou REJECTED : " + query.statut());
        }
        return loadDossierKycPort.findByStatut(query.statut());
    }
}
