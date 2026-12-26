package com.kartier.domain.exception;

/**
 * L'état actuel de la ressource ne permet pas l'opération (#28) : transition impossible, délai écoulé, ressource déjà
 * réglée, modification concurrente… Toutes les sous-classes sont traduites en 409 par la couche web. Le client relit
 * l'état de la ressource, qui fait autorité, avant de recommencer.
 */
public abstract class ConflitException extends RefusMetierException {

    protected ConflitException(CodeRefus code, String message) {
        super(code, message);
    }
}
