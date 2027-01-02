package com.kartier.application.port.in;

import com.kartier.domain.model.video.SessionVideo;

import java.util.UUID;

/**
 * Un participant d'une demande propose une consultation vidéo à l'autre (#40) : le client pour montrer ce qu'il faut
 * réparer, le prestataire pour chiffrer sans se déplacer. Une seule session vivante par demande à la fois ; l'autre
 * participant est notifié.
 */
public interface OuvrirSessionVideoUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton), jamais une valeur fournie par le client HTTP. */
    record Command(UUID demandeId, UUID userId) {}

    SessionVideo execute(Command command);
}
