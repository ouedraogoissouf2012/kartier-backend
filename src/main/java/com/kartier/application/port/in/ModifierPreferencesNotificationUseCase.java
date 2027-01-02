package com.kartier.application.port.in;

import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.PreferencesNotification;

import java.util.Map;
import java.util.UUID;

/**
 * L'utilisateur connecté accepte ou refuse des canaux (#39). Seuls les canaux cités changent : les autres gardent
 * leur réglage, donc un client qui n'en connaît pas encore un ne l'écrase pas.
 */
public interface ModifierPreferencesNotificationUseCase {

    /**
     * @param utilisateurId utilisateur authentifié (jeton)
     * @param reglages      pour chaque canal cité, {@code true} pour l'accepter, {@code false} pour le refuser
     */
    record Command(UUID utilisateurId, Map<CanalNotification, Boolean> reglages) {}

    PreferencesNotification execute(Command command);
}
