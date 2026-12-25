package com.kartier.web.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Le montant reçu ({@link java.math.BigDecimal}) doit avoir une valeur entière, quelle que soit son écriture JSON :
 * {@code 25000}, {@code 25000.0} (un {@code double} sérialisé par Dart) ou {@code 2.5E4} sont acceptés ;
 * {@code 25000.5} est refusé. {@code @Digits(fraction = 0)} ne convient pas : il juge l'échelle écrite, et refuserait
 * {@code 25000.0}. Une valeur absente est laissée à {@code @NotNull}.
 */
@Documented
@Constraint(validatedBy = MontantEntierValidator.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface MontantEntier {

    String message() default "Le montant doit être un nombre entier de francs CFA, sans décimale";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
