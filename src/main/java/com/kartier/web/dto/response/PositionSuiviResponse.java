package com.kartier.web.dto.response;

import com.kartier.domain.model.PositionSuivi;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Position du prestataire telle que l'API la présente (#11), en réponse HTTP comme en message STOMP sur
 * {@code /topic/tracking.{demandeId}}. Rien de plus que le nécessaire pour afficher un marqueur : ni identité du
 * prestataire, ni précision, ni historique. {@code recueLe} est l'instant de réception par le serveur (format des
 * autres dates de l'API, {@code LocalDateTime} ISO), qui permet d'afficher l'âge de la position.
 */
public record PositionSuiviResponse(
    UUID demandeId,
    double latitude,
    double longitude,
    LocalDateTime recueLe
) {
    public static PositionSuiviResponse de(PositionSuivi position) {
        return new PositionSuiviResponse(position.demandeId(), position.coordonnees().latitude(),
            position.coordonnees().longitude(), position.recueLe());
    }
}
