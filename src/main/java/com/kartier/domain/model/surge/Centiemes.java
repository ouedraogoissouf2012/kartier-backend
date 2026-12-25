package com.kartier.domain.model.surge;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Valeurs de la grille du surge, au centième au plus : refus de toute décimale de plus, jamais d'arrondi silencieux. */
final class Centiemes {

    private Centiemes() {
    }

    /** La valeur exprimée au centième (1.5 → 1.50, 1.250 → 1.25) ; refusée si elle a une décimale non nulle de plus. */
    static BigDecimal auCentieme(BigDecimal valeur, String quoi) {
        try {
            return valeur.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException plusFine) {
            throw new IllegalArgumentException(quoi + " au centième au plus attendu : " + valeur.toPlainString());
        }
    }

    /** La valeur au centième au plus, sans zéro final (3.00 → 3, 3.50 → 3.5, 10 → 10 et non 1E+1). */
    static BigDecimal reduite(BigDecimal valeur, String quoi) {
        BigDecimal reduite = auCentieme(valeur, quoi).stripTrailingZeros();
        return reduite.scale() < 0 ? reduite.setScale(0) : reduite;
    }
}
