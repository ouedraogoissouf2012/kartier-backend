package com.kartier.application.port.in;

import com.kartier.domain.model.video.SessionVideo;

import java.util.UUID;

/**
 * L'un des deux participants met fin à une consultation vidéo (#40) : raccrocher, ou retirer une proposition restée
 * sans réponse. C'est une transition, et non un signal, pour que la fin de la session soit journalisée.
 */
public interface TerminerSessionVideoUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton) ; {@code sessionId} vient du chemin. */
    record Command(UUID sessionId, UUID userId) {}

    SessionVideo execute(Command command);
}
