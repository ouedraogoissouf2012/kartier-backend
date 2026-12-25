package com.kartier.domain.model.surge;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Un palier de la grille du surge (#14) : quand le ratio demandes / prestataires est <b>strictement</b> supérieur au
 * seuil, le multiplicateur s'applique (un ratio égal au seuil ne le franchit pas).
 *
 * <p>Valeurs au centième au plus, normalisées à la construction : seuil sans zéro final (3, 3.5), multiplicateur au
 * centième (1.25, 2.00). Deux paliers de même valeur sont donc égaux, quelle que soit leur écriture.
 *
 * @param ratioSuperieurA seuil du ratio, positif ou nul
 * @param multiplicateur  strictement supérieur à 1 : un palier majore toujours
 */
public record PalierSurge(BigDecimal ratioSuperieurA, BigDecimal multiplicateur) {

    public PalierSurge {
        Objects.requireNonNull(ratioSuperieurA, "ratioSuperieurA");
        Objects.requireNonNull(multiplicateur, "multiplicateur");
        if (ratioSuperieurA.signum() < 0) {
            throw new IllegalArgumentException("Seuil de ratio négatif : " + ratioSuperieurA.toPlainString());
        }
        ratioSuperieurA = Centiemes.reduite(ratioSuperieurA, "Seuil de ratio");
        multiplicateur = Centiemes.auCentieme(multiplicateur, "Multiplicateur");
        if (multiplicateur.compareTo(BigDecimal.ONE) <= 0) {
            throw new IllegalArgumentException("Un palier majore : multiplicateur supérieur à 1 attendu, reçu " + multiplicateur);
        }
    }
}
