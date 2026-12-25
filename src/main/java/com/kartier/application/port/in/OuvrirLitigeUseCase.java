package com.kartier.application.port.in;

import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.MotifLitige;

import java.util.UUID;

/**
 * Un participant d'une demande acceptée ouvre un litige contre l'autre (#9) : signalement, statut OPEN. La partie
 * mise en cause est notifiée ; les fonds de la demande sont bloqués dès cet instant (#5).
 */
public interface OuvrirLitigeUseCase {

    /** {@code auteurId} est l'utilisateur authentifié (jeton), jamais une valeur fournie par le client HTTP. */
    record Command(UUID demandeId, UUID auteurId, MotifLitige motif, String description) {}

    Litige execute(Command command);
}
