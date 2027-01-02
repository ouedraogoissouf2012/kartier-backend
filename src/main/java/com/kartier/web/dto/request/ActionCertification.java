package com.kartier.web.dto.request;

import com.kartier.domain.model.certification.StatutCertification;

/**
 * Actions qu'un administrateur peut porter sur un dossier de badge (#38). Type dédié plutôt que
 * {@link StatutCertification} : NON_DEMANDEE et DEMANDEE n'existent pas pour cette API — elles ne viennent pas d'un
 * administrateur — ni dans le JSON accepté, ni dans la documentation OpenAPI (même principe que {@link DecisionKyc}).
 */
public enum ActionCertification {

    /** Prendre le dossier en charge : il sort de la file des demandes sans être encore tranché. */
    EN_REVUE(StatutCertification.EN_REVUE),

    /** Attribuer le badge. */
    CERTIFIEE(StatutCertification.CERTIFIEE),

    /** Refuser la demande ; le motif est obligatoire. */
    REFUSEE(StatutCertification.REFUSEE);

    private final StatutCertification statut;

    ActionCertification(StatutCertification statut) {
        this.statut = statut;
    }

    public StatutCertification versStatut() {
        return statut;
    }
}
