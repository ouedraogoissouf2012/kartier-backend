package com.kartier.domain.model.trustscore;

/**
 * Évaluations reçues par un prestataire : leur nombre et la somme de leurs notes. La somme plutôt que la
 * moyenne garde le calcul exact (pas de virgule flottante).
 *
 * @param nombre     nombre d'évaluations reçues
 * @param sommeNotes somme de leurs notes, chacune entre {@link #NOTE_MINIMALE} et {@link #NOTE_MAXIMALE}
 */
public record StatistiquesEvaluations(long nombre, long sommeNotes) {

    public static final int NOTE_MINIMALE = 1;
    public static final int NOTE_MAXIMALE = 5;

    public StatistiquesEvaluations {
        if (nombre < 0) {
            throw new IllegalArgumentException("Nombre d'évaluations négatif : " + nombre);
        }
        if (sommeNotes < Math.multiplyExact(nombre, NOTE_MINIMALE) || sommeNotes > Math.multiplyExact(nombre, NOTE_MAXIMALE)) {
            throw new IllegalArgumentException("Somme de notes " + sommeNotes + " impossible pour " + nombre
                + " évaluation(s) notées de " + NOTE_MINIMALE + " à " + NOTE_MAXIMALE);
        }
    }
}
