package com.kartier.domain.exception;

/**
 * L'utilisateur n'a pas le droit d'agir sur cette ressource. Toutes les sous-classes sont traduites
 * en 403 par la couche web : un nouveau cas de refus n'exige pas de nouveau gestionnaire.
 */
public abstract class AccesRefuseException extends RefusMetierException {

    /** Refus d'accès ordinaire : {@link CodeRefus#ACCES_REFUSE}. */
    protected AccesRefuseException(String message) {
        this(CodeRefus.ACCES_REFUSE, message);
    }

    protected AccesRefuseException(CodeRefus code, String message) {
        super(code, message);
    }
}
