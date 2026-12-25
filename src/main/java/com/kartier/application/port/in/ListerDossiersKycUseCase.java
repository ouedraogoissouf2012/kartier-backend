package com.kartier.application.port.in;

import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;

import java.util.List;
import java.util.UUID;

/** File d'examen des administrateurs (#8) : les dossiers d'un statut, le plus ancien soumis d'abord. */
public interface ListerDossiersKycUseCase {

    /** {@code adminId} est l'utilisateur authentifié (jeton) ; {@code statut} : PENDING, APPROVED ou REJECTED. */
    record Query(UUID adminId, StatutKyc statut) {}

    List<DossierKyc> execute(Query query);
}
