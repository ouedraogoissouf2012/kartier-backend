package com.kartier.application.port.in;

import java.util.UUID;

/** Marque comme lues toutes les notifications d'un utilisateur. */
public interface MarkNotificationsLuesUseCase {
    void execute(UUID destinataireId);
}
