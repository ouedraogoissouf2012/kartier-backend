package com.kartier.application.port.in;

import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Objects;
import java.util.UUID;

/**
 * File d'examen des administrateurs (#8) : les dossiers d'un statut, le plus ancien soumis d'abord, par pages (#32,
 * ADR 0013).
 */
public interface ListerDossiersKycUseCase {

    /** {@code adminId} est l'utilisateur authentifié (jeton) ; {@code statut} : PENDING, APPROVED ou REJECTED. */
    record Query(UUID adminId, StatutKyc statut, Pagination pagination) {
        public Query {
            Objects.requireNonNull(pagination, "pagination");
        }
    }

    Tranche<DossierKyc> execute(Query query);
}
