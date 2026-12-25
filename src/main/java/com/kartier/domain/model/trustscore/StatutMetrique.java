package com.kartier.domain.model.trustscore;

/** État d'une métrique dans un Trust Score : seule une métrique {@link #DISPONIBLE} entre dans le score. */
public enum StatutMetrique {

    /** Mesurée sur assez d'observations : elle a une valeur et pèse dans le score. */
    DISPONIBLE,

    /** La source existe, mais trop peu d'observations pour être significative : ni valeur, ni poids. */
    INSUFFISANT,

    /** Aucune source de données sur la plateforme : ni valeur, ni poids. */
    INDISPONIBLE
}
