package com.kartier.domain.model.matching;

/** Origine de la valeur d'une métrique du score de matching (#13). */
public enum StatutMetriqueMatching {

    /** Valeur tirée des données du prestataire et de la recherche. */
    MESUREE,

    /**
     * Valeur neutre, faute de mesure : le Trust Score d'un prestataire sans historique suffisant (NON_CALCULE) vaut
     * 1/2, ni puni ni favorisé.
     */
    NEUTRE
}
