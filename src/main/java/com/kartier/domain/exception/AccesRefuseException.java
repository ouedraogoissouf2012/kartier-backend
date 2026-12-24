package com.kartier.domain.exception;

/**
 * L'utilisateur n'a pas le droit d'agir sur cette ressource. Toutes les sous-classes sont traduites
 * en 403 par la couche web : un nouveau cas de refus n'exige pas de nouveau gestionnaire.
 */
public abstract class AccesRefuseException extends RuntimeException {
    protected AccesRefuseException(String message) {
        super(message);
    }
}
