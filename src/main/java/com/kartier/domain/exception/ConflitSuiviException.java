package com.kartier.domain.exception;

import com.kartier.domain.model.StatutDemande;

/**
 * La demande n'est pas en cours d'intervention ({@code EN_COURS}) : le prestataire n'y publie pas de position (#11).
 * Traduite en 409, {@link CodeRefus#SUIVI_HORS_INTERVENTION}.
 */
public class ConflitSuiviException extends ConflitException {

    private final StatutDemande statut;

    public ConflitSuiviException(StatutDemande statut) {
        super(CodeRefus.SUIVI_HORS_INTERVENTION,
            "Le suivi n'est possible que pendant l'intervention : cette demande est " + statut.libelle());
        this.statut = statut;
    }

    public StatutDemande getStatut() {
        return statut;
    }
}
