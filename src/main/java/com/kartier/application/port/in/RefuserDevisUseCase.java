package com.kartier.application.port.in;

import com.kartier.domain.model.Devis;

import java.util.UUID;

/** Le client de la demande refuse un devis en attente (#49). Le prestataire est notifié et peut en proposer un autre. */
public interface RefuserDevisUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton). */
    record Command(UUID devisId, UUID userId) {}

    Devis execute(Command command);
}
