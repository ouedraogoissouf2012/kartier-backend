package com.kartier.domain.exception;

/**
 * Un participant demande l'enregistrement d'un message texte (#12), traduit en 404. Levée seulement après le contrôle
 * de participation : un tiers reçoit toujours {@link AccesMessageRefuseException}.
 */
public class MessageVocalIntrouvableException extends RessourceIntrouvableException {
    public MessageVocalIntrouvableException() {
        super(CodeRefus.MESSAGE_VOCAL_INTROUVABLE, "Ce message n'est pas un message vocal");
    }
}
