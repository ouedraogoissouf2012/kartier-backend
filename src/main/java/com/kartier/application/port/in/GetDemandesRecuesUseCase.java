package com.kartier.application.port.in;

import com.kartier.domain.model.Demande;

import java.util.List;
import java.util.UUID;

/** Les demandes adressées à un prestataire, les plus récentes d'abord. */
public interface GetDemandesRecuesUseCase {
    List<Demande> execute(UUID prestataireId);
}
