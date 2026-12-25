package com.kartier.application.service;

import com.kartier.application.port.in.CheckSuiviAccessUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.domain.exception.AccesSuiviRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.PositionSuivi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Autorise l'abonnement STOMP au suivi d'une demande (#11) : la règle est {@link PositionSuivi#exigerLeClient}. */
@Service
@Transactional(readOnly = true)
public class CheckSuiviAccessService implements CheckSuiviAccessUseCase {

    private final LoadDemandePort loadDemandePort;

    public CheckSuiviAccessService(LoadDemandePort loadDemandePort) {
        this.loadDemandePort = loadDemandePort;
    }

    @Override
    public void execute(Query query) {
        Demande demande = loadDemandePort.findById(query.demandeId())
            .orElseThrow(AccesSuiviRefuseException::demandeInaccessible);
        PositionSuivi.exigerLeClient(demande, query.userId());
    }
}
