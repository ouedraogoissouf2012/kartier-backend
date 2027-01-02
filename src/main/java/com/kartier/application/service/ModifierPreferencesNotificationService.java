package com.kartier.application.service;

import com.kartier.application.port.in.ModifierPreferencesNotificationUseCase;
import com.kartier.application.port.out.PreferencesNotificationPort;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.PreferencesNotification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * L'utilisateur connecté accepte ou refuse des canaux (#39). Seuls les canaux cités changent : un client qui n'en
 * connaît pas encore un ne l'écrase pas, et un canal ajouté plus tard reste accepté par défaut.
 *
 * <p>Le refus d'un canal qui ne se refuse pas (la boîte de réception) est arrêté par le domaine
 * ({@link PreferencesNotification#avec}) ; la couche web ne le propose d'ailleurs pas.
 */
@Service
@Transactional
public class ModifierPreferencesNotificationService implements ModifierPreferencesNotificationUseCase {

    private final PreferencesNotificationPort preferencesNotificationPort;

    public ModifierPreferencesNotificationService(PreferencesNotificationPort preferencesNotificationPort) {
        this.preferencesNotificationPort = preferencesNotificationPort;
    }

    @Override
    public PreferencesNotification execute(Command command) {
        PreferencesNotification actuelles = preferencesNotificationPort.findByUtilisateurId(command.utilisateurId())
            .orElseGet(() -> PreferencesNotification.parDefaut(command.utilisateurId()));

        PreferencesNotification modifiees = actuelles;
        for (Map.Entry<CanalNotification, Boolean> reglage : command.reglages().entrySet()) {
            modifiees = modifiees.avec(reglage.getKey(), reglage.getValue());
        }
        return preferencesNotificationPort.enregistrer(modifiees);
    }
}
