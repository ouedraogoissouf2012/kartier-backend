package com.kartier.application.port.in;

import com.kartier.domain.model.notification.PreferencesNotification;

import java.util.UUID;

/**
 * Les préférences de canaux de l'utilisateur connecté (#39) ; celles par défaut — tous canaux acceptés — s'il n'a
 * jamais rien réglé.
 */
public interface GetPreferencesNotificationUseCase {

    PreferencesNotification execute(UUID utilisateurId);
}
