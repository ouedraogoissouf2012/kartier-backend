package com.kartier.application.port.out;

import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.UUID;

/** Lecture de la boîte de réception in-app. */
public interface LoadNotificationsRecuesPort {

    /**
     * Une page des notifications du destinataire, lues ou non, la plus récente d'abord (date, puis identifiant
     * décroissant), après le curseur de la pagination (#32, ADR 0013).
     */
    Tranche<NotificationRecue> findByDestinataire(UUID destinataireId, Pagination pagination);

    long countNonLues(UUID destinataireId);
}
