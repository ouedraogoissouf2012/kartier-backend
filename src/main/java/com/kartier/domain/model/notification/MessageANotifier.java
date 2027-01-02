package com.kartier.domain.model.notification;

import com.kartier.domain.model.Notification;

import java.util.Objects;
import java.util.UUID;

/**
 * Une notification telle qu'un canal externe la reçoit (#39) : son identifiant, son destinataire et son texte.
 *
 * <p>L'identifiant en fait partie parce qu'il est la <strong>référence d'idempotence</strong> du couple
 * (notification, canal) : un fournisseur qui reçoit deux fois le même envoi ne doit le délivrer qu'une fois. Le
 * destinataire est donné par son identifiant, jamais par son numéro ni son jeton d'appareil : c'est à l'adapter du
 * canal d'aller les chercher, et eux ne traversent pas la couche application.
 *
 * @param notificationId référence de l'envoi, unique par notification
 * @param destinataireId utilisateur à joindre
 * @param titre          titre, déjà borné par {@link Notification}
 * @param message        corps, déjà borné par {@link Notification}
 */
public record MessageANotifier(UUID notificationId, UUID destinataireId, String titre, String message) {

    public MessageANotifier {
        Objects.requireNonNull(notificationId, "notificationId");
        Objects.requireNonNull(destinataireId, "destinataireId");
        if (titre == null || titre.isBlank()) {
            throw new IllegalArgumentException("Le titre d'un message à notifier est obligatoire");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Le corps d'un message à notifier est obligatoire");
        }
    }
}
