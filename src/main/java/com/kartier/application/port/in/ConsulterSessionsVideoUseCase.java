package com.kartier.application.port.in;

import com.kartier.domain.model.video.SessionVideo;

import java.util.List;
import java.util.UUID;

/**
 * Journal des consultations vidéo d'une demande (#40), lisible par ses deux participants : qui a proposé, qui a
 * répondu, quand, et combien de temps la conversation a duré.
 *
 * <p>Le journal ne contient <b>aucun</b> contenu de signal : la négociation WebRTC n'est pas conservée.
 */
public interface ConsulterSessionsVideoUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton) ; {@code demandeId} vient du chemin. */
    record Query(UUID demandeId, UUID userId) {}

    List<SessionVideo> execute(Query query);
}
