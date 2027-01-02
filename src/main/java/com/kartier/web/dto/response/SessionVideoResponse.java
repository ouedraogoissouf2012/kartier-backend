package com.kartier.web.dto.response;

import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import com.kartier.web.websocket.DestinationVideo;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Une consultation vidéo telle que l'API la présente (#40), en réponse HTTP comme dans le journal d'une demande.
 *
 * <p>{@code destination} est la destination STOMP à laquelle s'abonner pour recevoir les signaux de l'autre
 * participant et les changements d'état : le client n'a pas à la reconstruire, donc le serveur reste seul maître de
 * sa forme. {@code dureeSecondes} est nulle tant que la conversation n'a pas eu lieu et pris fin.
 *
 * <p>Aucun contenu de signal : la négociation WebRTC n'est pas conservée (ADR 0019).
 */
public record SessionVideoResponse(
    UUID id,
    UUID demandeId,
    UUID initiateurId,
    UUID destinataireId,
    StatutSessionVideo statut,
    String destination,
    LocalDateTime proposeeLe,
    LocalDateTime rejointeLe,
    LocalDateTime closeLe,
    Long dureeSecondes
) {
    public static SessionVideoResponse de(SessionVideo session) {
        return new SessionVideoResponse(session.getId(), session.getDemandeId(), session.getInitiateurId(),
            session.getDestinataireId(), session.getStatut(), DestinationVideo.de(session.getId()),
            session.getProposeeLe(), session.getRejointeLe(), session.getCloseLe(),
            session.duree().map(Duration::toSeconds).orElse(null));
    }
}
