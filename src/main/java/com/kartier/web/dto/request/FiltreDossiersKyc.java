package com.kartier.web.dto.request;

import com.kartier.domain.model.kyc.StatutKyc;

/**
 * Statuts d'un dossier KYC enregistré, filtre de la file d'examen (#8). NOT_SUBMITTED en est absent : un prestataire
 * qui n'a rien soumis n'a pas de dossier.
 */
public enum FiltreDossiersKyc {
    PENDING(StatutKyc.PENDING),
    APPROVED(StatutKyc.APPROVED),
    REJECTED(StatutKyc.REJECTED);

    private final StatutKyc statut;

    FiltreDossiersKyc(StatutKyc statut) {
        this.statut = statut;
    }

    public StatutKyc versStatut() {
        return statut;
    }
}
