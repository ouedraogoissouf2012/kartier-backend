package com.kartier.application.port.out;

import com.kartier.domain.model.Notification;

/**
 * Port sortant : délivrer une notification à son destinataire.
 *
 * <p>Les use cases dépendent de ce contrat, jamais d'un canal concret. L'implémentation
 * actuelle ({@code InAppNotificationAdapter}) l'enregistre dans la boîte in-app, dans la
 * transaction du use case appelant : la notification est donc annulée avec lui.
 * Un canal externe (push, SMS, WhatsApp — issue #39) ne pourra pas offrir cette garantie
 * et devra passer par un envoi après validation de la transaction.
 */
public interface NotificationPort {

    void send(Notification notification);
}
