package com.kartier.web.validation;

import com.kartier.domain.model.PolitiqueMotDePasse;
import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Le mot de passe reçu doit respecter {@link PolitiqueMotDePasse} (#35) : au moins
 * {@value PolitiqueMotDePasse#LONGUEUR_MINIMALE} caractères et au plus
 * {@value PolitiqueMotDePasse#OCTETS_MAXIMUM} octets une fois encodé en UTF-8.
 *
 * <p>{@code @Size} ne convient pas pour la borne haute : il compte des caractères, alors que BCrypt tronque à
 * 72 <strong>octets</strong>. Un mot de passe de 40 caractères accentués pèse 80 octets et doit être refusé,
 * sans quoi sa fin ne serait jamais vérifiée. Une valeur absente est laissée à {@code @NotBlank}.
 */
@Documented
@Constraint(validatedBy = ValidateurMotDePasse.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface MotDePasseConforme {

    String message() default "Le mot de passe doit contenir au moins 12 caractères et au plus 72 octets";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
