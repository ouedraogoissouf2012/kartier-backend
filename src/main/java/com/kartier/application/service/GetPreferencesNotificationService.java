package com.kartier.application.service;

import com.kartier.application.port.in.GetPreferencesNotificationUseCase;
import com.kartier.application.port.out.PreferencesNotificationPort;
import com.kartier.domain.model.notification.PreferencesNotification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Les préférences de canaux de l'utilisateur connecté (#39). Celles par défaut — tous canaux acceptés — s'il n'a
 * jamais rien réglé : l'absence de ligne n'est pas une absence de réponse.
 *
 * <p>Aucun contrôle de rôle : tout utilisateur authentifié a des préférences, et ne lit jamais que les siennes
 * (l'identité vient du jeton, aucune route ne porte d'identifiant).
 */
@Service
@Transactional(readOnly = true)
public class GetPreferencesNotificationService implements GetPreferencesNotificationUseCase {

    private final PreferencesNotificationPort preferencesNotificationPort;

    public GetPreferencesNotificationService(PreferencesNotificationPort preferencesNotificationPort) {
        this.preferencesNotificationPort = preferencesNotificationPort;
    }

    @Override
    public PreferencesNotification execute(UUID utilisateurId) {
        return preferencesNotificationPort.findByUtilisateurId(utilisateurId)
            .orElseGet(() -> PreferencesNotification.parDefaut(utilisateurId));
    }
}
