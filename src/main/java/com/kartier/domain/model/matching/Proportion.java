package com.kartier.domain.model.matching;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Valeur normalisée d'une métrique du score de matching (#13) : une fraction exacte {@code numerateur / denominateur}
 * de [0, 1], 1 étant le plus favorable. Stockée réduite : deux proportions de même valeur sont égales. Aucune virgule
 * flottante : le score qui en découle est exact, puis arrondi une seule fois.
 */
public record Proportion(BigInteger numerateur, BigInteger denominateur) {

    public static final Proportion ZERO = new Proportion(BigInteger.ZERO, BigInteger.ONE);
    public static final Proportion UN = new Proportion(BigInteger.ONE, BigInteger.ONE);

    private static final BigInteger CENT = BigInteger.valueOf(100);

    public Proportion {
        Objects.requireNonNull(numerateur, "numerateur");
        Objects.requireNonNull(denominateur, "denominateur");
        if (denominateur.signum() <= 0 || numerateur.signum() < 0 || numerateur.compareTo(denominateur) > 0) {
            throw new IllegalArgumentException("Proportion hors de [0, 1] : " + numerateur + "/" + denominateur);
        }
        BigInteger pgcd = numerateur.gcd(denominateur);
        numerateur = numerateur.divide(pgcd);
        denominateur = denominateur.divide(pgcd);
    }

    public static Proportion de(long numerateur, long denominateur) {
        return new Proportion(BigInteger.valueOf(numerateur), BigInteger.valueOf(denominateur));
    }

    /** Quotient exact de deux décimaux : ramenés à la même échelle, leurs valeurs entières forment la fraction. */
    public static Proportion de(BigDecimal numerateur, BigDecimal denominateur) {
        int echelle = Math.max(numerateur.scale(), denominateur.scale());
        return new Proportion(
            numerateur.setScale(echelle, RoundingMode.UNNECESSARY).unscaledValue(),
            denominateur.setScale(echelle, RoundingMode.UNNECESSARY).unscaledValue());
    }

    /** En pourcentage de [0, 100], au dixième, la moitié vers le haut (affichage seulement). */
    public BigDecimal enPourcentageAuDixieme() {
        return new BigDecimal(numerateur.multiply(CENT)).divide(new BigDecimal(denominateur), 1, RoundingMode.HALF_UP);
    }
}
