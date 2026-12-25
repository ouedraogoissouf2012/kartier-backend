package com.kartier.domain.model.trustscore;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Détail d'une métrique dans un Trust Score.
 *
 * @param metrique     la métrique
 * @param statut       disponible, insuffisante ou indisponible
 * @param valeur       en pourcentage de [0, 100], au dixième ; seulement si {@link StatutMetrique#DISPONIBLE}
 * @param observations nombre d'observations ; absent si {@link StatutMetrique#INDISPONIBLE} (aucune source)
 */
public record ResultatMetrique(MetriqueTrustScore metrique, StatutMetrique statut, BigDecimal valeur, Long observations) {

    private static final BigDecimal CENT = BigDecimal.valueOf(100);

    public ResultatMetrique {
        Objects.requireNonNull(metrique, "metrique");
        Objects.requireNonNull(statut, "statut");
        if ((statut == StatutMetrique.DISPONIBLE) != (valeur != null)) {
            throw new IllegalArgumentException(metrique + " : une valeur existe si et seulement si la métrique est disponible");
        }
        if ((statut == StatutMetrique.INDISPONIBLE) != (observations == null)) {
            throw new IllegalArgumentException(metrique + " : le nombre d'observations est absent si et seulement si la métrique est indisponible");
        }
        if (observations != null && observations < 0) {
            throw new IllegalArgumentException(metrique + " : nombre d'observations négatif");
        }
        if (valeur != null) {
            valeur = auDixieme(metrique, valeur);
            if (valeur.signum() < 0 || valeur.compareTo(CENT) > 0) {
                throw new IllegalArgumentException(metrique + " : valeur hors de [0, 100] : " + valeur);
            }
        }
    }

    public static ResultatMetrique disponible(MetriqueTrustScore metrique, BigDecimal valeur, long observations) {
        return new ResultatMetrique(metrique, StatutMetrique.DISPONIBLE, valeur, observations);
    }

    public static ResultatMetrique insuffisant(MetriqueTrustScore metrique, long observations) {
        return new ResultatMetrique(metrique, StatutMetrique.INSUFFISANT, null, observations);
    }

    public static ResultatMetrique indisponible(MetriqueTrustScore metrique) {
        return new ResultatMetrique(metrique, StatutMetrique.INDISPONIBLE, null, null);
    }

    private static BigDecimal auDixieme(MetriqueTrustScore metrique, BigDecimal valeur) {
        try {
            return valeur.setScale(1, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException plusPrecise) {
            throw new IllegalArgumentException(metrique + " : valeur plus précise que le dixième : " + valeur, plusPrecise);
        }
    }
}
