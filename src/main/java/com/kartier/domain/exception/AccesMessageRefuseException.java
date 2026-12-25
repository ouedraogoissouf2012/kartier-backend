package com.kartier.domain.exception;

/**
 * L'utilisateur ne participe pas à la conversation du message demandé (#12). Également levée pour un message
 * inexistant : un tiers ne doit pas pouvoir distinguer les deux cas, ni apprendre le type d'un message d'autrui.
 */
public class AccesMessageRefuseException extends AccesRefuseException {
    public AccesMessageRefuseException() {
        super("Message inaccessible");
    }
}
