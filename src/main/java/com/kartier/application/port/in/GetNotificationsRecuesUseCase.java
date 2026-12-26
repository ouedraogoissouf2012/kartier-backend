package com.kartier.application.port.in;

import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Objects;
import java.util.UUID;

/** La boîte de réception in-app d'un utilisateur, les notifications les plus récentes d'abord, par pages (#32, ADR 0013). */
public interface GetNotificationsRecuesUseCase {

    record Query(UUID destinataireId, Pagination pagination) {
        public Query {
            Objects.requireNonNull(pagination, "pagination");
        }
    }

    Tranche<NotificationRecue> execute(Query query);
}
