package com.kartier.application.port.in;

import com.kartier.domain.model.notification.CanalNotification;

import java.util.Optional;
import java.util.UUID;

/**
 * Monte d'un barreau la cascade d'une notification (#39) : tente le canal que le domaine désigne, enregistre la
 * tentative, et s'arrête là. Le barreau suivant sera tenté au passage suivant de la planification, une fois son
 * délai écoulé.
 *
 * <p>Idempotent : deux appels concurrents sur la même notification n'envoient qu'une fois (la trace est unique en
 * base), et un appel sur une notification ouverte ou dont la cascade est épuisée n'envoie rien.
 */
public interface EscaladerNotificationUseCase {

    /**
     * @param canal     canal tenté, ou vide si rien n'était dû
     * @param envoye    le fournisseur a accepté l'envoi
     * @param detail    référence de l'envoi, ou raison de son indisponibilité ; vide si rien n'était dû
     */
    record Resultat(Optional<CanalNotification> canal, boolean envoye, String detail) {

        /** Rien n'était dû : notification ouverte, délai non écoulé, canal refusé ou cascade épuisée. */
        public static Resultat rienAFaire() {
            return new Resultat(Optional.empty(), false, "");
        }
    }

    Resultat execute(UUID notificationId);
}
