package com.kartier.application.port.in;

import com.kartier.domain.model.litige.Litige;

import java.util.UUID;

/**
 * Une partie fait passer son litige au palier suivant (#9) : signalement → médiation → arbitrage, dans les délais de
 * {@link com.kartier.domain.model.litige.StatutLitige}. L'autre partie et les administrateurs sont notifiés.
 */
public interface EscaladerLitigeUseCase {

    /** {@code acteurId} est l'utilisateur authentifié (jeton). */
    record Command(UUID litigeId, UUID acteurId) {}

    Litige execute(Command command);
}
