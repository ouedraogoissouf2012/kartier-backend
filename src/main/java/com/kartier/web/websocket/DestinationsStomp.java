package com.kartier.web.websocket;

import java.util.UUID;

/**
 * Destinations STOMP sur lesquelles l'API diffuse. Les abonnements à ces destinations sont autorisés par
 * {@link AutorisationStompInterceptor}.
 */
public final class DestinationsStomp {

    private DestinationsStomp() {
    }

    /** Messages d'une conversation, textes et vocaux, diffusés après leur enregistrement (#22, #12). */
    public static String conversation(UUID conversationId) {
        return "/topic/conversation." + conversationId;
    }
}
