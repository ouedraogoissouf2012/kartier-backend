package com.kartier.application.port.in;

import com.kartier.domain.model.Demande;

import java.util.List;
import java.util.UUID;

/** Les demandes passées par un client, les plus récentes d'abord. */
public interface GetDemandesClientUseCase {
    List<Demande> execute(UUID clientId);
}
