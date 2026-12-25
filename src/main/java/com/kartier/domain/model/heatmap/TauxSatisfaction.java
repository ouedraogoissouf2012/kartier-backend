package com.kartier.domain.model.heatmap;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Taux de satisfaction d'un quartier (#15) : <b>part des notes de {@value #NOTE_SATISFAISANTE} ou 5 étoiles</b> parmi
 * les notes révélées données par les clients aux prestataires sur les demandes du quartier (le relevé est défini par
 * {@code LoadActiviteQuartiersPort}).
 *
 * <ul>
 *   <li><b>Seuil de 4</b> : sur une échelle de 1 à 5, 4 (« satisfait ») et 5 (« très satisfait ») sont les deux notes
 *       favorables, définition usuelle d'un taux de satisfaction ; 3 est neutre.</li>
 *   <li><b>Au moins {@value #NOTES_MINIMALES} notes</b>, sinon {@link StatutSatisfaction#NON_CALCULE} : le taux d'un
 *       quartier se compare à celui des autres sur une carte ; à 3 notes, un seul client le ferait varier de 33 points,
 *       à 5 de 20. Le seuil protège aussi chaque client : en dessous, ni le taux ni le nombre de notes favorables ne
 *       sont publiés, seulement le nombre de notes, et la note d'un client isolé ne se lit pas dans le taux.</li>
 *   <li><b>Affichage</b> : en pourcentage, au dixième, la moitié vers le haut (comme les métriques du Trust Score),
 *       calculé en décimal exact.</li>
 * </ul>
 *
 * @param statut              calculé ou non
 * @param notes               nombre de notes révélées retenues
 * @param notesSatisfaisantes notes de 4 ou 5 étoiles ; seulement si calculé
 * @param pourcentage         {@code 100 × notesSatisfaisantes / notes}, au dixième ; seulement si calculé
 */
public record TauxSatisfaction(StatutSatisfaction statut, long notes, Long notesSatisfaisantes, BigDecimal pourcentage) {

    /** Note minimale d'un client satisfait. */
    public static final int NOTE_SATISFAISANTE = 4;

    /** Nombre minimal de notes révélées pour publier un taux. */
    public static final int NOTES_MINIMALES = 5;

    private static final BigDecimal CENT = BigDecimal.valueOf(100);

    public TauxSatisfaction {
        Objects.requireNonNull(statut, "statut");
        if (notes < 0) {
            throw new IllegalArgumentException("Nombre de notes négatif : " + notes);
        }
        boolean calcule = statut == StatutSatisfaction.CALCULE;
        if (calcule != (notes >= NOTES_MINIMALES)) {
            throw new IllegalArgumentException("Un taux est calculé si et seulement s'il repose sur au moins "
                + NOTES_MINIMALES + " notes : " + statut + " sur " + notes);
        }
        if (calcule != (notesSatisfaisantes != null) || calcule != (pourcentage != null)) {
            throw new IllegalArgumentException("Le taux et les notes satisfaisantes existent si et seulement si le taux est calculé");
        }
        if (calcule) {
            if (notesSatisfaisantes < 0 || notesSatisfaisantes > notes) {
                throw new IllegalArgumentException("Notes satisfaisantes hors de [0, " + notes + "] : " + notesSatisfaisantes);
            }
            if (!pourcentage.equals(pourcentage(notesSatisfaisantes, notes))) {
                throw new IllegalArgumentException("Taux " + pourcentage + " différent de " + notesSatisfaisantes + "/" + notes);
            }
        }
    }

    /** Taux d'une répartition de notes révélées. */
    public static TauxSatisfaction mesurer(RepartitionNotes repartition) {
        long notes = Objects.requireNonNull(repartition, "repartition").total();
        if (notes < NOTES_MINIMALES) {
            return new TauxSatisfaction(StatutSatisfaction.NON_CALCULE, notes, null, null);
        }
        long satisfaisantes = repartition.auMoins(NOTE_SATISFAISANTE);
        return new TauxSatisfaction(StatutSatisfaction.CALCULE, notes, satisfaisantes, pourcentage(satisfaisantes, notes));
    }

    private static BigDecimal pourcentage(long satisfaisantes, long notes) {
        return BigDecimal.valueOf(satisfaisantes).multiply(CENT).divide(BigDecimal.valueOf(notes), 1, RoundingMode.HALF_UP);
    }
}
