package com.kartier.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Une notification telle qu'elle figure dans la boîte de réception in-app de son destinataire,
 * avec son état lu / non lu. À distinguer de {@link Notification}, le message sortant envoyé
 * sur un canal (qui n'a ni identifiant ni état de lecture).
 */
public record NotificationRecue(UUID id, String titre, String message, boolean lue, LocalDateTime createdAt) {
}
