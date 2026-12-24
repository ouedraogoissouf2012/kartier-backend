package com.kartier.application.port.in;

import java.util.UUID;

/** Nombre de notifications non lues d'un utilisateur. */
public interface CountNotificationsNonLuesUseCase {
    long execute(UUID destinataireId);
}
