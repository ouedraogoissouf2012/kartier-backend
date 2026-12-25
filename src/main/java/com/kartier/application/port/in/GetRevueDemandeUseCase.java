package com.kartier.application.port.in;

import com.kartier.domain.model.VueRevue;

import java.util.UUID;

/**
 * Revue en double aveugle d'une demande vue par l'un de ses participants (#7) : sa note, et celle de l'autre
 * partie une fois révélée.
 */
public interface GetRevueDemandeUseCase {

    /** {@code lecteurId} : l'utilisateur authentifié, qui doit participer à la demande. */
    record Query(UUID demandeId, UUID lecteurId) {}

    VueRevue execute(Query query);
}
