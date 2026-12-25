package com.kartier.domain.model.heatmap;

import com.kartier.domain.model.trustscore.StatistiquesEvaluations;

/**
 * Nombre de notes révélées de chaque valeur, de 1 à 5 étoiles ({@link StatistiquesEvaluations#NOTE_MINIMALE} à
 * {@link StatistiquesEvaluations#NOTE_MAXIMALE}). Les faits bruts : la règle de satisfaction s'applique ensuite
 * ({@link TauxSatisfaction}), si bien que la base n'en connaît pas le seuil.
 */
public record RepartitionNotes(long note1, long note2, long note3, long note4, long note5) {

    public static final RepartitionNotes AUCUNE = new RepartitionNotes(0, 0, 0, 0, 0);

    public RepartitionNotes {
        if (note1 < 0 || note2 < 0 || note3 < 0 || note4 < 0 || note5 < 0) {
            throw new IllegalArgumentException("Nombre de notes négatif");
        }
    }

    /** Nombre total de notes. */
    public long total() {
        return auMoins(StatistiquesEvaluations.NOTE_MINIMALE);
    }

    /** Nombre de notes d'au moins {@code note} étoiles. */
    public long auMoins(int note) {
        if (note < StatistiquesEvaluations.NOTE_MINIMALE || note > StatistiquesEvaluations.NOTE_MAXIMALE) {
            throw new IllegalArgumentException("Une note va de " + StatistiquesEvaluations.NOTE_MINIMALE + " à "
                + StatistiquesEvaluations.NOTE_MAXIMALE + " étoiles");
        }
        long[] parNote = {note1, note2, note3, note4, note5};
        long somme = 0;
        for (int valeur = note; valeur <= StatistiquesEvaluations.NOTE_MAXIMALE; valeur++) {
            somme = Math.addExact(somme, parNote[valeur - 1]);
        }
        return somme;
    }
}
