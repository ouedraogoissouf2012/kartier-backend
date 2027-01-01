package com.kartier.application.port.in;

import com.kartier.domain.model.Devis;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Objects;
import java.util.UUID;

/**
 * Historique des devis d'une demande, le plus récent d'abord, réservé à ses deux participants (#49), par pages (#32,
 * ADR 0013) : un prestataire peut remplacer son devis autant de fois que la demande le permet.
 */
public interface GetDevisDemandeUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton). */
    record Query(UUID demandeId, UUID userId, Pagination pagination) {
        public Query {
            Objects.requireNonNull(pagination, "pagination");
        }
    }

    Tranche<Devis> execute(Query query);
}
