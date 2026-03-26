package com.kartier.application.port.out;

import com.kartier.domain.model.Demande;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoadDemandePort {
    Optional<Demande> findById(UUID id);
    List<Demande> findByClientId(UUID clientId);
    List<Demande> findByPrestataireId(UUID prestataireId);
}
