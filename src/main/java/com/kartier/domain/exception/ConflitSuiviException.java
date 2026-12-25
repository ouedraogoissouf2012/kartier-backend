package com.kartier.domain.exception;

import com.kartier.domain.model.StatutDemande;

/**
 * La demande n'est pas en cours d'intervention ({@code EN_COURS}) : le prestataire n'y publie pas de position (#11).
 * Traduite en 409.
 */
public class ConflitSuiviException extends RuntimeException {

    private final StatutDemande statut;

    public ConflitSuiviException(StatutDemande statut) {
        super("La demande est " + statut + " : le suivi n'est possible que pendant l'intervention (EN_COURS)");
        this.statut = statut;
    }

    public StatutDemande getStatut() {
        return statut;
    }
}
