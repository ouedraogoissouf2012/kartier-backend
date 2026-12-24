package com.kartier.domain.exception;

/**
 * L'utilisateur ne participe pas à la conversation (#22). Également levée pour une conversation
 * inexistante : un tiers ne doit pas pouvoir distinguer les deux cas.
 */
public class AccesConversationRefuseException extends AccesRefuseException {
    public AccesConversationRefuseException() {
        super("Conversation inaccessible");
    }
}
