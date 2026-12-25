package com.kartier.domain.model.trustscore;

/** Le Trust Score a-t-il pu être calculé ? */
public enum StatutTrustScore {

    /** Au moins une métrique comportementale est disponible : le score existe. */
    CALCULE,

    /**
     * Aucune métrique comportementale disponible (prestataire sans historique suffisant) : pas de score,
     * plutôt qu'un score qui le pénaliserait ou le favoriserait sans fondement.
     */
    NON_CALCULE
}
