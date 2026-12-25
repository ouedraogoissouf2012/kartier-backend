package com.kartier.application.port.in;

import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** File d'examen des administrateurs (#9) : les litiges aux statuts demandés, le plus ancien ouvert d'abord. */
public interface ListerLitigesAdminUseCase {

    /** {@code adminId} est l'utilisateur authentifié (jeton) ; au moins un statut. */
    record Query(UUID adminId, Set<StatutLitige> statuts) {
        public Query {
            statuts = Set.copyOf(statuts);
            if (statuts.isEmpty()) {
                throw new IllegalArgumentException("Au moins un statut de litige");
            }
        }
    }

    List<Litige> execute(Query query);
}
