package com.kartier.application.port.in;

import com.kartier.domain.model.Demande;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Objects;
import java.util.UUID;

/** Les demandes adressées à un prestataire, les plus récentes d'abord, par pages (#32, ADR 0013). */
public interface GetDemandesRecuesUseCase {

    record Query(UUID prestataireId, Pagination pagination) {
        public Query {
            Objects.requireNonNull(pagination, "pagination");
        }
    }

    Tranche<Demande> execute(Query query);
}
