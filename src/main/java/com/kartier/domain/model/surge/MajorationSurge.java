package com.kartier.domain.model.surge;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Majoration indicative d'un quartier, produite par {@link GrilleSurge#majorationPour} (#14).
 *
 * @param ratio          demandes / max(prestataires, 1), au centième <b>supérieur</b> : il dépasse un seuil (au centième)
 *                       si et seulement si le ratio exact le dépasse ; il n'est qu'affiché, les paliers comparent le
 *                       ratio exact
 * @param palier         rang du palier franchi le plus haut (1 pour le premier), 0 si aucun
 * @param multiplicateur au centième, de 1,00 (aucun palier) au plafond de la grille
 * @param plafonne       vrai si le palier franchi dépassait le plafond, et a été ramené au plafond
 */
public record MajorationSurge(BigDecimal ratio, int palier, BigDecimal multiplicateur, boolean plafonne) {

    public MajorationSurge {
        Objects.requireNonNull(ratio, "ratio");
        Objects.requireNonNull(multiplicateur, "multiplicateur");
        if (ratio.signum() < 0) {
            throw new IllegalArgumentException("Ratio négatif : " + ratio.toPlainString());
        }
        if (palier < 0) {
            throw new IllegalArgumentException("Rang de palier négatif : " + palier);
        }
        ratio = Centiemes.auCentieme(ratio, "Ratio");
        multiplicateur = Centiemes.auCentieme(multiplicateur, "Multiplicateur");
        if (multiplicateur.compareTo(BigDecimal.ONE) < 0) {
            throw new IllegalArgumentException("Une majoration ne baisse jamais le prix : multiplicateur " + multiplicateur);
        }
    }
}
