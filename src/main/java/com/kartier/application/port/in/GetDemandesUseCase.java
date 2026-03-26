package com.kartier.application.port.in;

import com.kartier.domain.model.Demande;

import java.util.List;
import java.util.UUID;

public interface GetDemandesUseCase {

    List<Demande> getByClient(UUID clientId);

    List<Demande> getByPrestataire(UUID prestataireId);
}
