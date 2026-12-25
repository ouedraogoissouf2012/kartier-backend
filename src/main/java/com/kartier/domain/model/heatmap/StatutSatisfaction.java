package com.kartier.domain.model.heatmap;

/** État du taux de satisfaction d'un quartier (#15), sur le modèle du Trust Score. */
public enum StatutSatisfaction {

    /** Au moins {@link TauxSatisfaction#NOTES_MINIMALES} notes révélées : le taux est publié. */
    CALCULE,

    /** Trop peu de notes révélées pour un taux significatif : seul leur nombre est publié. */
    NON_CALCULE
}
