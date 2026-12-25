package com.kartier.domain.model.trustscore;

/**
 * Valeur normalisée d'une métrique : une fraction exacte {@code numerateur / denominateur} de [0, 1]
 * (1 = le plus favorable), et le nombre d'observations dont elle est tirée. La fraction est stockée réduite,
 * si bien que deux mesures de même valeur et de même nombre d'observations sont égales.
 *
 * <p>Une mesure sans observation ({@link #sansObservation()}) n'a pas de valeur : elle s'écrit 0/0.
 *
 * @param numerateur   entre 0 et {@code denominateur}
 * @param denominateur strictement positif dès qu'il y a une observation
 * @param observations nombre d'observations (évaluations, demandes clôturées…)
 */
public record Mesure(long numerateur, long denominateur, long observations) {

    private static final Mesure SANS_OBSERVATION = new Mesure(0, 0, 0);

    public Mesure {
        if (observations < 0) {
            throw new IllegalArgumentException("Nombre d'observations négatif : " + observations);
        }
        if (observations == 0) {
            if (numerateur != 0 || denominateur != 0) {
                throw new IllegalArgumentException("Une mesure sans observation n'a pas de valeur : " + numerateur + "/" + denominateur);
            }
        } else {
            if (denominateur <= 0 || numerateur < 0 || numerateur > denominateur) {
                throw new IllegalArgumentException("Mesure hors de [0, 1] : " + numerateur + "/" + denominateur);
            }
            long pgcd = pgcd(numerateur, denominateur);
            numerateur /= pgcd;
            denominateur /= pgcd;
        }
    }

    /** Source existante, mais aucune observation (aucune évaluation, aucune demande clôturée…). */
    public static Mesure sansObservation() {
        return SANS_OBSERVATION;
    }

    /**
     * Note moyenne ramenée linéairement de [1, 5] à [0, 1] : {@code (moyenne − 1) / 4}, soit
     * {@code (somme − n) / 4n} pour n évaluations. Une moyenne de 1 vaut 0, une moyenne de 5 vaut 1.
     */
    public static Mesure note(StatistiquesEvaluations evaluations) {
        long nombre = evaluations.nombre();
        if (nombre == 0) {
            return sansObservation();
        }
        int amplitude = StatistiquesEvaluations.NOTE_MAXIMALE - StatistiquesEvaluations.NOTE_MINIMALE;
        return new Mesure(
            evaluations.sommeNotes() - Math.multiplyExact(nombre, StatistiquesEvaluations.NOTE_MINIMALE),
            Math.multiplyExact(nombre, amplitude),
            nombre);
    }

    /** Taux de complétion : {@code terminées / (terminées + annulées)}, sur les demandes clôturées. */
    public static Mesure completion(BilanDemandes bilan) {
        long cloturees = Math.addExact(bilan.terminees(), bilan.annulees());
        if (cloturees == 0) {
            return sansObservation();
        }
        return new Mesure(bilan.terminees(), cloturees, cloturees);
    }

    /**
     * 1 − taux de litiges perdus : {@code 1 − pertes / prestations}, soit {@code (100n − pertes) / 100n} pour n
     * prestations dont l'issue est connue et des pertes en centièmes de litige ({@link BilanLitiges}).
     */
    public static Mesure litiges(BilanLitiges bilan) {
        long prestations = bilan.prestations();
        if (prestations == 0) {
            return sansObservation();
        }
        long centiemes = Math.multiplyExact(prestations, 100L);
        return new Mesure(centiemes - bilan.pertesEnCentiemes(), centiemes, prestations);
    }

    /** Compte vérifié : 1, sinon 0 ; un seul fait observé. */
    public static Mesure verification(boolean verifie) {
        return new Mesure(verifie ? 1 : 0, 1, 1);
    }

    /** {@code false} pour une mesure sans observation, qui n'a donc pas de valeur. */
    public boolean aDesObservations() {
        return observations > 0;
    }

    private static long pgcd(long a, long b) {
        while (b != 0) {
            long reste = a % b;
            a = b;
            b = reste;
        }
        return a;
    }
}
