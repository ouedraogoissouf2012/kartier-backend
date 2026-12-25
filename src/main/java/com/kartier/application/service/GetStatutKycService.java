package com.kartier.application.service;

import com.kartier.application.port.in.GetStatutKycUseCase;
import com.kartier.application.port.out.LoadDossierKycPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.kyc.DossierKyc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Statut KYC du prestataire connecté (#8) : son dossier, ou NOT_SUBMITTED s'il n'a rien soumis. */
@Service
@Transactional(readOnly = true)
public class GetStatutKycService implements GetStatutKycUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadDossierKycPort loadDossierKycPort;

    public GetStatutKycService(LoadUserPort loadUserPort, LoadDossierKycPort loadDossierKycPort) {
        this.loadUserPort = loadUserPort;
        this.loadDossierKycPort = loadDossierKycPort;
    }

    @Override
    public DossierKyc execute(UUID prestataireId) {
        User prestataire = loadUserPort.findById(prestataireId)
            .filter(User::isPrestataire)
            .orElseThrow(AccesKycRefuseException::dossierReserveAuxPrestataires);
        return loadDossierKycPort.findByPrestataireId(prestataire.getId())
            .orElseGet(() -> DossierKyc.nonSoumis(prestataire.getId()));
    }
}
