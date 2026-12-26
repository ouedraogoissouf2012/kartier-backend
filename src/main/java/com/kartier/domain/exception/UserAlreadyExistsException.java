package com.kartier.domain.exception;

/** Un compte existe déjà avec cette adresse e-mail : 409, {@link CodeRefus#COMPTE_EXISTANT}. */
public class UserAlreadyExistsException extends ConflitException {
    public UserAlreadyExistsException(String email) {
        super(CodeRefus.COMPTE_EXISTANT, "Un compte existe déjà avec l'adresse : " + email);
    }
}
