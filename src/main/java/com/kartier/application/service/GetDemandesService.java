package com.kartier.application.service;

import com.kartier.application.port.in.GetDemandesUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.domain.model.Demande;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class GetDemandesService implements GetDemandesUseCase {

    private final LoadDemandePort loadDemandePort;

    public GetDemandesService(LoadDemandePort loadDemandePort) {
        this.loadDemandePort = loadDemandePort;
    }

    @Override
    public List<Demande> getByClient(UUID clientId) {
        return loadDemandePort.findByClientId(clientId);
    }

    @Override
    public List<Demande> getByPrestataire(UUID prestataireId) {
        return loadDemandePort.findByPrestataireId(prestataireId);
    }
}
