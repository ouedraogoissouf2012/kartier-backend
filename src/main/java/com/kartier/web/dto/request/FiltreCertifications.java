package com.kartier.web.dto.request;

import com.kartier.domain.model.certification.StatutCertification;

/**
 * Statuts d'un dossier de badge enregistré, filtre de la file d'examen (#38). NON_DEMANDEE en est absent : un
 * prestataire qui n'a jamais demandé le badge n'a pas de dossier.
 */
public enum FiltreCertifications {
    DEMANDEE(StatutCertification.DEMANDEE),
    EN_REVUE(StatutCertification.EN_REVUE),
    CERTIFIEE(StatutCertification.CERTIFIEE),
    REFUSEE(StatutCertification.REFUSEE);

    private final StatutCertification statut;

    FiltreCertifications(StatutCertification statut) {
        this.statut = statut;
    }

    public StatutCertification versStatut() {
        return statut;
    }
}
