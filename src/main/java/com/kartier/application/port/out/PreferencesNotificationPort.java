package com.kartier.application.port.out;

import com.kartier.domain.model.notification.PreferencesNotification;

import java.util.Optional;
import java.util.UUID;

/**
 * Préférences de canaux d'un utilisateur (#39). Un utilisateur qui n'a rien réglé n'a pas de ligne : c'est
 * l'appelant qui en déduit {@link PreferencesNotification#parDefaut}, et non une ligne écrite d'avance pour chaque
 * compte.
 */
public interface PreferencesNotificationPort {

    Optional<PreferencesNotification> findByUtilisateurId(UUID utilisateurId);

    /** Enregistre ou remplace les préférences de cet utilisateur. */
    PreferencesNotification enregistrer(PreferencesNotification preferences);
}
