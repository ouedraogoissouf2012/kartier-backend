package com.kartier.bootstrap.planification;

import com.kartier.application.port.in.EscaladerNotificationUseCase;
import com.kartier.application.port.in.ListerNotificationsAEscaladerUseCase;
import com.kartier.domain.model.notification.CanalNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Cascade des notifications (#39), intervalle et délai initial : {@code kartier.notifications.escalade.*}
 * ({@code docs/configuration.md}).
 *
 * <p>Chaque notification est escaladée dans sa propre transaction, d'un barreau au plus par passage. Idempotente et
 * sûre à plusieurs instances : la tentative est réservée avant tout envoi, et l'instance qui perd la réservation
 * n'envoie rien. Une erreur sur une notification est journalisée et n'empêche pas de traiter les suivantes — un
 * fournisseur qui tombe ne doit pas bloquer la file entière.
 *
 * <p>C'est d'ici, et non du use case qui crée la notification, que partent les envois externes : une transaction ne
 * rembobine pas un SMS. Le Javadoc de {@code NotificationPort} l'annonçait pour cette issue.
 */
@Component
public class PlanificationNotifications {

    private static final Logger LOG = LoggerFactory.getLogger(PlanificationNotifications.class);

    private final ListerNotificationsAEscaladerUseCase listerNotificationsAEscalader;
    private final EscaladerNotificationUseCase escaladerNotification;

    public PlanificationNotifications(ListerNotificationsAEscaladerUseCase listerNotificationsAEscalader,
                                      EscaladerNotificationUseCase escaladerNotification) {
        this.listerNotificationsAEscalader = listerNotificationsAEscalader;
        this.escaladerNotification = escaladerNotification;
    }

    @Scheduled(initialDelayString = "${kartier.notifications.escalade.delai-initial}",
               fixedDelayString = "${kartier.notifications.escalade.intervalle}")
    public void escalader() {
        Map<CanalNotification, Integer> envoyes = new EnumMap<>(CanalNotification.class);
        Map<CanalNotification, Integer> indisponibles = new EnumMap<>(CanalNotification.class);
        int echecs = 0;

        for (UUID notification : listerNotificationsAEscalader.execute()) {
            try {
                EscaladerNotificationUseCase.Resultat resultat = escaladerNotification.execute(notification);
                resultat.canal().ifPresent(canal -> {
                    Map<CanalNotification, Integer> compteur = resultat.envoye() ? envoyes : indisponibles;
                    compteur.merge(canal, 1, Integer::sum);
                });
            } catch (RuntimeException erreur) {
                echecs++;
                LOG.error("Notification {} : escalade impossible", notification, erreur);
            }
        }

        if (!envoyes.isEmpty() || !indisponibles.isEmpty() || echecs > 0) {
            LOG.info("Notifications : envoyées {}, indisponibles {}, {} en échec", envoyes, indisponibles, echecs);
        }
    }
}
