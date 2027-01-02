package com.kartier.application.fake;

import com.kartier.application.port.out.PreferencesNotificationPort;
import com.kartier.domain.model.notification.PreferencesNotification;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Préférences de canaux en mémoire (substitut LSP de {@code PreferencesNotificationPersistenceAdapter}). Comme
 * l'adapter réel, un utilisateur sans réglage n'a <b>pas</b> d'entrée, et des préférences sans aucun refus n'en
 * laissent pas non plus : c'est l'appelant qui en déduit celles par défaut.
 */
public class InMemoryPreferencesNotification implements PreferencesNotificationPort {

    private final Map<UUID, PreferencesNotification> parUtilisateur = new LinkedHashMap<>();

    @Override
    public Optional<PreferencesNotification> findByUtilisateurId(UUID utilisateurId) {
        return Optional.ofNullable(parUtilisateur.get(utilisateurId));
    }

    @Override
    public PreferencesNotification enregistrer(PreferencesNotification preferences) {
        if (preferences.refuses().isEmpty()) {
            parUtilisateur.remove(preferences.utilisateurId());
        } else {
            parUtilisateur.put(preferences.utilisateurId(), preferences);
        }
        return preferences;
    }

    /** Pose des préférences sans passer par {@link #enregistrer} (arrange des tests). */
    public void existe(PreferencesNotification preferences) {
        parUtilisateur.put(preferences.utilisateurId(), preferences);
    }
}
