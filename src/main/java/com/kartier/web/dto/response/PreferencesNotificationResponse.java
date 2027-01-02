package com.kartier.web.dto.response;

import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.PreferencesNotification;

import java.util.Arrays;
import java.util.List;

/**
 * Préférences de canaux d'un utilisateur (#39). <b>Tous</b> les canaux sont rendus, acceptés comme refusés, chacun
 * avec son libellé et le délai au bout duquel il est tenté : le client affiche l'écran des réglages sans connaître
 * la liste des canaux ni la règle de la cascade, et un canal ajouté côté serveur y apparaît sans nouvelle version.
 *
 * @param canaux les canaux, dans l'ordre de la cascade
 */
public record PreferencesNotificationResponse(List<CanalItem> canaux) {

    /**
     * @param canal        code stable du canal
     * @param libelle      texte affichable
     * @param accepte      l'utilisateur accepte ce canal
     * @param modifiable   ce canal peut être refusé ; faux pour la boîte de réception
     * @param delaiMinutes minutes après la création au bout desquelles il est tenté, si la notification reste non lue
     */
    public record CanalItem(CanalNotification canal, String libelle, boolean accepte, boolean modifiable,
                            long delaiMinutes) {}

    public static PreferencesNotificationResponse from(PreferencesNotification preferences) {
        return new PreferencesNotificationResponse(Arrays.stream(CanalNotification.values())
            .map(canal -> new CanalItem(canal, canal.libelle(), preferences.accepte(canal), canal.estFacultatif(),
                canal.delaiApresCreation().toMinutes()))
            .toList());
    }
}
