package com.kartier.domain.exception;

/**
 * La ressource demandée n'existe pas. Toutes les sous-classes sont traduites en 404 par la couche web :
 * un nouveau cas d'absence n'exige pas de nouveau gestionnaire.
 */
public abstract class RessourceIntrouvableException extends RefusMetierException {
    protected RessourceIntrouvableException(CodeRefus code, String message) {
        super(code, message);
    }
}
