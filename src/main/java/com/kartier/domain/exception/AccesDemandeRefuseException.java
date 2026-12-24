package com.kartier.domain.exception;

/** L'utilisateur ne participe pas à la demande, ou son rôle ne l'autorise pas à cette action (#21). */
public class AccesDemandeRefuseException extends RuntimeException {
    public AccesDemandeRefuseException(String message) {
        super(message);
    }
}
