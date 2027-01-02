package com.kartier.web.validation;

import com.kartier.domain.model.PolitiqueMotDePasse;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Applique {@link PolitiqueMotDePasse} à la saisie HTTP (#35). Une valeur absente ou vide est acceptée ici et
 * laissée à {@code @NotBlank}, pour que le client reçoive « le mot de passe est obligatoire » plutôt qu'un
 * message de longueur. La valeur reçue n'est ni journalisée ni recopiée dans le message de refus.
 */
public class ValidateurMotDePasse implements ConstraintValidator<MotDePasseConforme, String> {

    @Override
    public boolean isValid(String motDePasse, ConstraintValidatorContext contexte) {
        if (motDePasse == null || motDePasse.isBlank()) {
            return true;
        }
        return PolitiqueMotDePasse.conforme(motDePasse);
    }
}
