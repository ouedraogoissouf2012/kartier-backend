package com.kartier.application.port.in;

import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.UUID;

/**
 * File d'examen des administrateurs (#38) : les dossiers de badge d'un statut, la demande la plus ancienne d'abord,
 * par pages (#32, ADR 0013).
 */
public interface ListerCertificationsUseCase {

    /** {@code adminId} est l'utilisateur authentifié (jeton) ; {@code statut} est un statut enregistré. */
    record Query(UUID adminId, StatutCertification statut, Pagination pagination) {}

    Tranche<Certification> execute(Query query);
}
