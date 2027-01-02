package com.kartier.application.port.in;

import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;

import java.util.UUID;

/**
 * Le destinataire d'une proposition de consultation vidéo la rejoint ou la décline (#40). L'initiateur est prévenu
 * en temps réel.
 */
public interface RepondreSessionVideoUseCase {

    /**
     * {@code userId} est l'utilisateur authentifié (jeton) ; {@code sessionId} vient du chemin ; {@code cible} vaut
     * EN_COURS (rejoindre) ou REFUSEE (décliner) — les autres statuts ne viennent pas d'une réponse et sont refusés
     * par le domaine.
     */
    record Command(UUID sessionId, UUID userId, StatutSessionVideo cible) {}

    SessionVideo execute(Command command);
}
