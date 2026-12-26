package com.kartier.domain.exception;

/** Adresse e-mail ou mot de passe incorrect, sans dire lequel : 401, {@link CodeRefus#IDENTIFIANTS_INVALIDES}. */
public class InvalidCredentialsException extends AuthentificationRefuseeException {
    public InvalidCredentialsException() {
        super(CodeRefus.IDENTIFIANTS_INVALIDES, "Email ou mot de passe incorrect");
    }
}
