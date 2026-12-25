package com.kartier.application.port.in;

import com.kartier.domain.model.litige.Litige;

import java.util.List;
import java.util.UUID;

/** Les litiges d'une demande, retirés compris, le plus récent d'abord : participants et administrateurs (#9). */
public interface ListerLitigesDemandeUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton). */
    record Query(UUID demandeId, UUID userId) {}

    List<Litige> execute(Query query);
}
