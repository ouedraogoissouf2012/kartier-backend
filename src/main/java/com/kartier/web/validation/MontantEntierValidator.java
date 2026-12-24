package com.kartier.web.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.math.BigDecimal;

/** Valide {@link MontantEntier} : une valeur entière, sans tenir compte des zéros décimaux écrits. */
public class MontantEntierValidator implements ConstraintValidator<MontantEntier, BigDecimal> {

    @Override
    public boolean isValid(BigDecimal montant, ConstraintValidatorContext contexte) {
        // La taille du nombre est bornée en amont (Jackson : 1000 caractères au plus) et par @Max.
        return montant == null || montant.stripTrailingZeros().scale() <= 0;
    }
}
