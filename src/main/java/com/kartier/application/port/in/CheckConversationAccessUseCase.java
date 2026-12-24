package com.kartier.application.port.in;

import java.util.UUID;

/**
 * Vérifie qu'un utilisateur peut suivre une conversation en temps réel (abonnement STOMP, #22).
 * Lève {@code AccesConversationRefuseException} sinon, y compris si la conversation n'existe pas.
 */
public interface CheckConversationAccessUseCase {

    record Query(UUID conversationId, UUID userId) {}

    void execute(Query query);
}
