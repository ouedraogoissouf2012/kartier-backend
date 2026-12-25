package com.kartier.domain.model.matching;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Détail d'une métrique dans un score de matching (#13), pour l'expliquer (infobulle du mobile).
 *
 * @param metrique la métrique
 * @param valeur   sa valeur normalisée, en pourcentage de [0, 100], au dixième (le score, lui, est calculé sur la
 *                 valeur exacte)
 * @param statut   mesurée, ou neutre faute de mesure
 */
public record ResultatMetriqueMatching(MetriqueMatching metrique, BigDecimal valeur, StatutMetriqueMatching statut) {

    private static final BigDecimal CENT = BigDecimal.valueOf(100);

    public ResultatMetriqueMatching {
        Objects.requireNonNull(metrique, "metrique");
        Objects.requireNonNull(valeur, "valeur");
        Objects.requireNonNull(statut, "statut");
        valeur = PourcentageAuDixieme.exiger(valeur, metrique + " : valeur");
        if (valeur.signum() < 0 || valeur.compareTo(CENT) > 0) {
            throw new IllegalArgumentException(metrique + " : valeur hors de [0, 100] : " + valeur);
        }
    }

    public static ResultatMetriqueMatching mesuree(MetriqueMatching metrique, BigDecimal valeur) {
        return new ResultatMetriqueMatching(metrique, valeur, StatutMetriqueMatching.MESUREE);
    }

    public static ResultatMetriqueMatching neutre(MetriqueMatching metrique, BigDecimal valeur) {
        return new ResultatMetriqueMatching(metrique, valeur, StatutMetriqueMatching.NEUTRE);
    }

    /** Ramène une valeur au dixième sans arrondir : une valeur plus précise est une erreur. */
    static final class PourcentageAuDixieme {

        private PourcentageAuDixieme() {
        }

        static BigDecimal exiger(BigDecimal valeur, String quoi) {
            try {
                return valeur.setScale(1, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException plusPrecise) {
                throw new IllegalArgumentException(quoi + " plus précise que le dixième : " + valeur, plusPrecise);
            }
        }
    }
}
