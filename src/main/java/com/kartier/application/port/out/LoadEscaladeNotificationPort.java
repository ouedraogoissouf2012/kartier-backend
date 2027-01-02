package com.kartier.application.port.out;

import com.kartier.domain.model.notification.EtatEscalade;
import com.kartier.domain.model.notification.MessageANotifier;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Lecture de ce qu'il faut pour escalader une notification (#39). */
public interface LoadEscaladeNotificationPort {

    /**
     * Les notifications dont un barreau de la cascade peut être dû : non ouvertes, et dont tous les canaux n'ont pas
     * été tentés. La plus ancienne d'abord, au plus {@code limite} à la fois : un passage de la planification reste
     * borné, quel que soit le retard accumulé.
     *
     * <p>Le tri n'est qu'une présélection : c'est {@code EscaladeNotification} qui tranche, sur l'état complet.
     */
    List<UUID> aEscalader(LocalDateTime maintenant, int limite);

    /** L'état complet d'une notification, préférences de son destinataire comprises ; vide si elle n'existe plus. */
    Optional<EtatEscalade> etat(UUID notificationId);

    /** Le texte à transmettre à un canal externe ; vide si la notification n'existe plus. */
    Optional<MessageANotifier> message(UUID notificationId);
}
