package com.kartier.domain.model;

/**
 * Cycle de vie d'un devis (#49). Un devis naît {@code PROPOSE} ; il en sort une seule fois, vers {@code ACCEPTE}
 * ou {@code REFUSE} (décision du client), ou {@code REMPLACE} (nouvelle proposition du prestataire). Ces trois
 * statuts sont définitifs : un devis accepté n'est plus modifiable.
 */
public enum StatutDevis {
    PROPOSE,
    ACCEPTE,
    REFUSE,
    REMPLACE;

    /** Libellé présentable dans un message à l'utilisateur (#28) : « ce devis a déjà été refusé ». */
    public String libelle() {
        return switch (this) {
            case PROPOSE -> "proposé";
            case ACCEPTE -> "accepté";
            case REFUSE -> "refusé";
            case REMPLACE -> "remplacé";
        };
    }

    /**
     * Un devis actif occupe sa demande : il y en a au plus un par demande (index unique partiel
     * {@code ux_devis_actif_par_demande}, migration V13, à garder aligné sur cette méthode).
     */
    public boolean estActif() {
        // switch exhaustif : un nouveau statut ne compile pas tant qu'on n'a pas tranché (et aligné V13).
        return switch (this) {
            case PROPOSE, ACCEPTE -> true;
            case REFUSE, REMPLACE -> false;
        };
    }
}
