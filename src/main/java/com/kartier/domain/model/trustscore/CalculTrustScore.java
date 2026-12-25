package com.kartier.domain.model.trustscore;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Calcul du Trust Score d'un prestataire (#6) : fonction pure, déterministe et exacte (aucune virgule flottante).
 *
 * <h2>Formule</h2>
 * Formule de référence de l'issue, chaque métrique valant de 0 à 1 :
 * <pre>
 *   0,30 × note + 0,25 × complétion + 0,15 × réponse + 0,15 × vérification + 0,15 × (1 − taux de litiges)
 * </pre>
 * Valeur de chaque métrique ({@link Mesure}) :
 * <ul>
 *   <li><b>note</b> : (moyenne − 1) / 4, sur toutes les évaluations reçues ;</li>
 *   <li><b>complétion</b> : terminées / (terminées + annulées), sur les demandes clôturées ;</li>
 *   <li><b>vérification</b> : 1 si le compte est vérifié par un administrateur, 0 sinon ;</li>
 *   <li><b>litiges</b> (#9) : 1 − pertes / prestations dont l'issue est connue ({@link Mesure#litiges}) ;</li>
 *   <li><b>réponse</b> : aucune source aujourd'hui (#56), donc indisponible.</li>
 * </ul>
 *
 * <h2>Métriques sans données : poids redistribué</h2>
 * Une métrique n'entre dans le score que si elle est {@link StatutMetrique#DISPONIBLE} : mesurée, et sur au
 * moins {@value #OBSERVATIONS_MINIMALES} observations pour une métrique comportementale (une seule pour la
 * vérification, qui est un fait). Une métrique absente ne vaut pas 0 : son poids est retiré, et les poids
 * restants gardent leurs proportions. Avec D l'ensemble des métriques disponibles :
 * <pre>
 *   score = arrondi( 100 × Σ_{m ∈ D} poids(m) × valeur(m) / Σ_{m ∈ D} poids(m) )
 * </pre>
 * calculé en fractions exactes, puis arrondi à l'entier, la moitié vers le haut (62,5 → 63).
 * La {@linkplain TrustScore#couverture() couverture} vaut Σ_{m ∈ D} poids(m) : la part de la formule réellement
 * appuyée sur des données (85 % au mieux tant que le temps de réponse n'a pas de source).
 *
 * <h2>Prestataire sans historique</h2>
 * Si aucune métrique comportementale n'est disponible, le score est {@link StatutTrustScore#NON_CALCULE} :
 * la vérification seule donnerait 100 ou 0, ce qui favoriserait ou pénaliserait sans fondement.
 *
 * <p>La valeur affichée de chaque métrique disponible est en pourcentage, au dixième, la moitié vers le haut ;
 * le score, lui, est calculé sur les valeurs exactes.
 */
public final class CalculTrustScore {

    /** Observations minimales pour qu'une métrique comportementale soit significative. */
    public static final int OBSERVATIONS_MINIMALES = 3;

    private static final BigInteger CENT = BigInteger.valueOf(100);

    private CalculTrustScore() {
    }

    /**
     * @param mesures la mesure de chaque métrique pour laquelle une source existe ; une métrique absente
     *                de la table est {@link StatutMetrique#INDISPONIBLE}
     */
    public static TrustScore calculer(Map<MetriqueTrustScore, Mesure> mesures) {
        Objects.requireNonNull(mesures, "mesures");

        List<ResultatMetrique> resultats = new ArrayList<>();
        Fraction somme = Fraction.ZERO;
        int poidsRetenus = 0;
        boolean activiteMesuree = false;

        for (MetriqueTrustScore metrique : MetriqueTrustScore.values()) {
            Mesure mesure = mesures.get(metrique);
            if (mesure == null) {
                resultats.add(ResultatMetrique.indisponible(metrique));
            } else if (mesure.observations() < observationsRequises(metrique)) {
                resultats.add(ResultatMetrique.insuffisant(metrique, mesure.observations()));
            } else {
                resultats.add(ResultatMetrique.disponible(metrique, enPourcentageAuDixieme(mesure), mesure.observations()));
                somme = somme.plus(metrique.poids(), mesure);
                poidsRetenus += metrique.poids();
                activiteMesuree |= metrique.estComportementale();
            }
        }

        if (!activiteMesuree) {
            return new TrustScore(StatutTrustScore.NON_CALCULE, null, resultats);
        }
        return new TrustScore(StatutTrustScore.CALCULE, somme.enScoreSur(poidsRetenus), resultats);
    }

    private static long observationsRequises(MetriqueTrustScore metrique) {
        return metrique.estComportementale() ? OBSERVATIONS_MINIMALES : 1;
    }

    private static BigDecimal enPourcentageAuDixieme(Mesure mesure) {
        return BigDecimal.valueOf(mesure.numerateur()).multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(mesure.denominateur()), 1, RoundingMode.HALF_UP);
    }

    /** Somme exacte de termes {@code poids × numérateur / dénominateur}. */
    private record Fraction(BigInteger numerateur, BigInteger denominateur) {

        static final Fraction ZERO = new Fraction(BigInteger.ZERO, BigInteger.ONE);

        Fraction plus(int poids, Mesure mesure) {
            BigInteger denominateurMesure = BigInteger.valueOf(mesure.denominateur());
            BigInteger terme = BigInteger.valueOf(poids).multiply(BigInteger.valueOf(mesure.numerateur()));
            return new Fraction(
                numerateur.multiply(denominateurMesure).add(terme.multiply(denominateur)),
                denominateur.multiply(denominateurMesure));
        }

        /** {@code 100 × this / poidsTotal}, arrondi à l'entier, la moitié vers le haut (division exacte de BigDecimal). */
        int enScoreSur(int poidsTotal) {
            return new BigDecimal(numerateur.multiply(CENT))
                .divide(new BigDecimal(denominateur.multiply(BigInteger.valueOf(poidsTotal))), 0, RoundingMode.HALF_UP)
                .intValueExact();
        }
    }
}
