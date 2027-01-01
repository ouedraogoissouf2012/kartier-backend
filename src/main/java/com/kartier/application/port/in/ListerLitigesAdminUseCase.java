package com.kartier.application.port.in;

import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * File d'examen des administrateurs (#9) : les litiges aux statuts demandés, le plus ancien ouvert d'abord, par pages
 * (#32, ADR 0013).
 */
public interface ListerLitigesAdminUseCase {

    /** {@code adminId} est l'utilisateur authentifié (jeton) ; au moins un statut. */
    record Query(UUID adminId, Set<StatutLitige> statuts, Pagination pagination) {
        public Query {
            statuts = Set.copyOf(statuts);
            if (statuts.isEmpty()) {
                throw new IllegalArgumentException("Au moins un statut de litige");
            }
            Objects.requireNonNull(pagination, "pagination");
        }
    }

    Tranche<Litige> execute(Query query);
}
