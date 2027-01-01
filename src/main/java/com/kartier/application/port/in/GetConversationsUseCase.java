package com.kartier.application.port.in;

import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Objects;
import java.util.UUID;

/** Les conversations d'un utilisateur, client ou prestataire, la plus récente d'abord, par pages (#32, ADR 0013). */
public interface GetConversationsUseCase {

    record Query(UUID userId, Pagination pagination) {
        public Query {
            Objects.requireNonNull(pagination, "pagination");
        }
    }

    Tranche<Conversation> execute(Query query);
}
