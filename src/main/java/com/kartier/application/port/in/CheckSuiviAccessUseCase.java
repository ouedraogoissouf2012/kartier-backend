package com.kartier.application.port.in;

import java.util.UUID;

/**
 * Vérifie qu'un utilisateur peut suivre en temps réel la position du prestataire d'une demande (abonnement STOMP,
 * #11) : seul le client de la demande. Lève {@code AccesSuiviRefuseException} sinon, y compris si la demande
 * n'existe pas.
 */
public interface CheckSuiviAccessUseCase {

    record Query(UUID demandeId, UUID userId) {}

    void execute(Query query);
}
