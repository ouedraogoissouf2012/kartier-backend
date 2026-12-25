package com.kartier.application.port.in;

import com.kartier.domain.model.PositionSuivi;

import java.util.UUID;

/**
 * Le prestataire d'une demande en cours d'intervention publie sa position (#11). Elle remplace la précédente, puis est
 * diffusée en temps réel au client de la demande.
 */
public interface PublierPositionUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton), jamais une valeur fournie par le client HTTP. */
    record Command(UUID demandeId, UUID userId, double latitude, double longitude) {}

    PositionSuivi execute(Command command);
}
