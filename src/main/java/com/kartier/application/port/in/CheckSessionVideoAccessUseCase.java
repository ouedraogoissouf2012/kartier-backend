package com.kartier.application.port.in;

import java.util.UUID;

/**
 * Vérifie qu'un utilisateur peut suivre une session de consultation vidéo en temps réel (abonnement STOMP, #40).
 * Lève {@code AccesSessionVideoRefuseException} sinon, y compris si la session n'existe pas.
 */
public interface CheckSessionVideoAccessUseCase {

    record Query(UUID sessionId, UUID userId) {}

    void execute(Query query);
}
