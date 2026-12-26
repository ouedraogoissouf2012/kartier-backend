package com.kartier.domain.model.cohorte;

/** Statut de la rétention d'un segment de cohorte à un jalon (#17). */
public enum StatutRetention {

    /** Jalon observable et segment non vide : actifs et taux publiés. */
    MESUREE,

    /**
     * Jalon pas encore observable pour tout le mois (sa date d'observation n'est pas atteinte) : ni actifs ni taux. Jamais
     * 0 % pour une mesure qui n'est pas encore possible.
     */
    EN_COURS,

    /** Jalon observable, mais aucun inscrit dans le segment : aucun taux n'a de sens. */
    SANS_INSCRIT
}
