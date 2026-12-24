package com.kartier.application.service;

import com.kartier.application.port.in.GetDemandesRecuesUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.domain.model.Demande;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class GetDemandesRecuesService implements GetDemandesRecuesUseCase {

    private final LoadDemandePort loadDemandePort;

    public GetDemandesRecuesService(LoadDemandePort loadDemandePort) {
        this.loadDemandePort = loadDemandePort;
    }

    @Override
    public List<Demande> execute(UUID prestataireId) {
        return loadDemandePort.findByPrestataireId(prestataireId);
    }
}
