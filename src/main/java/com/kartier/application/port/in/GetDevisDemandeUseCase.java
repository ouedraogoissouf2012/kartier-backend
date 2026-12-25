package com.kartier.application.port.in;

import com.kartier.domain.model.Devis;

import java.util.List;
import java.util.UUID;

/** Historique des devis d'une demande, le plus récent d'abord, réservé à ses deux participants (#49). */
public interface GetDevisDemandeUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton). */
    record Query(UUID demandeId, UUID userId) {}

    List<Devis> execute(Query query);
}
