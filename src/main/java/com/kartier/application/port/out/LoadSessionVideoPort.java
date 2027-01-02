package com.kartier.application.port.out;

import com.kartier.domain.model.video.SessionVideo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Lecture des sessions de consultation vidéo (#40), dans la transaction du use case appelant.
 */
public interface LoadSessionVideoPort {

    /** La session, quel que soit son état ; vide si elle n'existe pas. */
    Optional<SessionVideo> findById(UUID sessionId);

    /**
     * La session encore vivante de la demande : ni close, ni expirée à {@code maintenant}. Il ne peut y en avoir
     * qu'une, ce que garantit l'index unique partiel de la migration V30.
     *
     * <p>{@code maintenant} est passé plutôt que lu en base : l'expiration se déduit des dates
     * ({@link SessionVideo#expiree}), et le use case et la base doivent la déduire du même instant.
     */
    Optional<SessionVideo> findOuverteByDemandeId(UUID demandeId, LocalDateTime maintenant);

    /** Journal des sessions de la demande, de la plus récente à la plus ancienne. */
    List<SessionVideo> findByDemandeId(UUID demandeId);
}
