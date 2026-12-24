package com.kartier.application.port.in;

import com.kartier.domain.model.User;

import java.util.UUID;

/** Accorde ou retire le statut « vérifié » d'un utilisateur (action d'administration). */
public interface ToggleUserVerifieUseCase {
    User execute(UUID userId);
}
