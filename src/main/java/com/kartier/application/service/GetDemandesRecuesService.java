package com.kartier.application.service;

import com.kartier.application.port.in.GetDemandesRecuesUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GetDemandesRecuesService implements GetDemandesRecuesUseCase {

    private final LoadDemandePort loadDemandePort;

    public GetDemandesRecuesService(LoadDemandePort loadDemandePort) {
        this.loadDemandePort = loadDemandePort;
    }

    @Override
    public Tranche<Demande> execute(Query query) {
        return loadDemandePort.findByPrestataireId(query.prestataireId(), query.pagination());
    }
}
