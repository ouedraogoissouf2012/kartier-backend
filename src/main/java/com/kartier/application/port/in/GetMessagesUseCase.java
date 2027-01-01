package com.kartier.application.port.in;

import com.kartier.domain.model.Message;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Objects;
import java.util.UUID;

/**
 * Historique d'une conversation, réservé à ses participants (#22), lu par pages en remontant le temps (#32, ADR 0013) :
 * la première page contient les messages les plus récents ; chaque page est rendue dans l'ordre chronologique (du plus
 * ancien au plus récent), et son curseur mène aux messages qui la précèdent.
 */
public interface GetMessagesUseCase {

    /** {@code lecteurId} : l'utilisateur authentifié, qui doit participer à la conversation (#22). */
    record Query(UUID conversationId, UUID lecteurId, Pagination pagination) {
        public Query {
            Objects.requireNonNull(pagination, "pagination");
        }
    }

    Tranche<Message> execute(Query query);
}
