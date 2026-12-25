package com.kartier.application.port.in;

import com.kartier.domain.model.litige.Litige;

import java.util.UUID;

/**
 * L'auteur retire son litige tant qu'il n'est qu'un signalement (#9) : statut CLOSED, définitif pour lui. La partie
 * mise en cause est notifiée ; les fonds ne sont plus bloqués par ce litige.
 */
public interface RetirerLitigeUseCase {

    /** {@code acteurId} est l'utilisateur authentifié (jeton). */
    record Command(UUID litigeId, UUID acteurId) {}

    Litige execute(Command command);
}
