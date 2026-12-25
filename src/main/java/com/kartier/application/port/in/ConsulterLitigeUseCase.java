package com.kartier.application.port.in;

import com.kartier.domain.model.litige.Litige;

import java.util.UUID;

/** Un litige, pour un participant de sa demande ou un administrateur actif (#9). */
public interface ConsulterLitigeUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton). */
    record Query(UUID litigeId, UUID userId) {}

    Litige execute(Query query);
}
