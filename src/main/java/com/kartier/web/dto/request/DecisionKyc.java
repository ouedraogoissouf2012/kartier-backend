package com.kartier.web.dto.request;

import com.kartier.domain.model.kyc.StatutKyc;

/**
 * Décisions qu'un administrateur peut prononcer sur une pièce d'identité (#8). Type dédié plutôt que
 * {@link StatutKyc} : NOT_SUBMITTED et PENDING n'existent pas pour cette API, ni dans le JSON accepté ni dans la
 * documentation OpenAPI (même principe que {@link RoleInscription}).
 */
public enum DecisionKyc {
    APPROVED(StatutKyc.APPROVED),
    REJECTED(StatutKyc.REJECTED);

    private final StatutKyc statut;

    DecisionKyc(StatutKyc statut) {
        this.statut = statut;
    }

    public StatutKyc versStatut() {
        return statut;
    }
}
