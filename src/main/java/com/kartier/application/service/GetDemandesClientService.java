package com.kartier.application.service;

import com.kartier.application.port.in.GetDemandesClientUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.domain.model.Demande;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class GetDemandesClientService implements GetDemandesClientUseCase {

    private final LoadDemandePort loadDemandePort;

    public GetDemandesClientService(LoadDemandePort loadDemandePort) {
        this.loadDemandePort = loadDemandePort;
    }

    @Override
    public List<Demande> execute(UUID clientId) {
        return loadDemandePort.findByClientId(clientId);
    }
}
