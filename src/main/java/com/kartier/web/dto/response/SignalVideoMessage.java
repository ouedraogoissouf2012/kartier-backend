package com.kartier.web.dto.response;

import com.kartier.domain.model.video.SignalVideo;
import com.kartier.domain.model.video.TypeSignal;

import java.util.UUID;

/**
 * Message diffusé sur {@code /topic/video.{sessionId}} lorsqu'un participant émet un signal de négociation (#40).
 *
 * <p>{@code emetteurId} est là parce que les deux participants sont abonnés à la même destination : chacun reçoit
 * aussi ses propres signaux, et les ignore en comparant cet identifiant au sien. Une destination par participant
 * aurait évité cet écho, au prix d'une mécanique d'abonnements nominatifs que l'API n'a pas (ADR 0019).
 *
 * <p>{@code contenu} est opaque : le serveur ne l'a ni lu ni transformé.
 */
public record SignalVideoMessage(
    UUID sessionId,
    UUID emetteurId,
    TypeSignal type,
    String contenu
) {
    public static SignalVideoMessage de(UUID sessionId, UUID emetteurId, SignalVideo signal) {
        return new SignalVideoMessage(sessionId, emetteurId, signal.type(), signal.contenu());
    }
}
