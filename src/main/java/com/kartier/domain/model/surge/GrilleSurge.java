package com.kartier.domain.model.surge;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 * Grille du surge pricing (#14) : paliers stricts sur le ratio demandes / prestataires, et plafond du multiplicateur.
 * Fonction pure, déterministe et exacte (aucune virgule flottante).
 *
 * <h2>Calcul</h2>
 * Avec D demandes ouvertes et P prestataires disponibles, le dénominateur vaut {@code max(P, 1)} : sans prestataire, le
 * ratio est celui d'un quartier qui en aurait un. Jamais de division par zéro, et pas de saut à l'infini : une demande
 * isolée dans un quartier sans prestataire ne majore pas, et le départ du dernier prestataire ne fait pas retomber la
 * majoration. Un palier est franchi si {@code D > seuil × max(P, 1)} (comparaison exacte, sans division) ; le plus haut
 * palier franchi donne le multiplicateur, ramené au plafond s'il le dépasse.
 *
 * <h2>Validité</h2>
 * Seuils et multiplicateurs strictement croissants, multiplicateurs supérieurs à 1, plafond d'au moins 1, valeurs au
 * centième au plus : la majoration ne baisse jamais quand les demandes augmentent, n'augmente jamais quand les
 * prestataires augmentent, et le ratio affiché au centième supérieur reste cohérent avec les paliers.
 *
 * @param paliers paliers par seuil croissant (copiés)
 * @param plafond multiplicateur maximal, au centième
 */
public record GrilleSurge(List<PalierSurge> paliers, BigDecimal plafond) {

    private static final BigDecimal SANS_MAJORATION = new BigDecimal("1.00");

    /**
     * Grille de l'issue : ratio &gt; 3 → ×1,25, &gt; 5 → ×1,50, &gt; 10 → ×2,00, plafond ×2,50. Le plafond est
     * inatteignable avec ces paliers : c'est un garde-fou, appliqué si une grille future le dépasse.
     */
    public static final GrilleSurge REFERENCE = new GrilleSurge(List.of(
        new PalierSurge(new BigDecimal("3"), new BigDecimal("1.25")),
        new PalierSurge(new BigDecimal("5"), new BigDecimal("1.50")),
        new PalierSurge(new BigDecimal("10"), new BigDecimal("2.00"))),
        new BigDecimal("2.50"));

    public GrilleSurge {
        paliers = List.copyOf(Objects.requireNonNull(paliers, "paliers"));
        plafond = Centiemes.auCentieme(Objects.requireNonNull(plafond, "plafond"), "Plafond");
        if (plafond.compareTo(BigDecimal.ONE) < 0) {
            throw new IllegalArgumentException("Plafond inférieur à ×1 : " + plafond);
        }
        for (int i = 1; i < paliers.size(); i++) {
            PalierSurge precedent = paliers.get(i - 1);
            PalierSurge palier = paliers.get(i);
            if (palier.ratioSuperieurA().compareTo(precedent.ratioSuperieurA()) <= 0) {
                throw new IllegalArgumentException("Seuils strictement croissants attendus : " + paliers);
            }
            if (palier.multiplicateur().compareTo(precedent.multiplicateur()) <= 0) {
                throw new IllegalArgumentException("Multiplicateurs strictement croissants attendus : " + paliers);
            }
        }
    }

    /**
     * @param demandes     demandes ouvertes, positif ou nul
     * @param prestataires prestataires disponibles, positif ou nul
     */
    public MajorationSurge majorationPour(long demandes, long prestataires) {
        if (demandes < 0 || prestataires < 0) {
            throw new IllegalArgumentException("Compte négatif : " + demandes + " demandes, " + prestataires + " prestataires");
        }
        BigDecimal demande = BigDecimal.valueOf(demandes);
        BigDecimal offre = BigDecimal.valueOf(Math.max(prestataires, 1));

        int palier = 0;
        BigDecimal multiplicateur = SANS_MAJORATION;
        for (int rang = 1; rang <= paliers.size(); rang++) {
            PalierSurge candidat = paliers.get(rang - 1);
            if (demande.compareTo(candidat.ratioSuperieurA().multiply(offre)) > 0) {
                palier = rang;
                multiplicateur = candidat.multiplicateur();
            }
        }
        boolean plafonne = multiplicateur.compareTo(plafond) > 0;
        return new MajorationSurge(
            demande.divide(offre, 2, RoundingMode.CEILING),
            palier,
            plafonne ? plafond : multiplicateur,
            plafonne);
    }
}
