package com.kartier.application.port.out;

import com.kartier.domain.model.NotificationRecue;

import java.util.List;
import java.util.UUID;

/** Lecture de la boîte de réception in-app. */
public interface LoadNotificationsRecuesPort {

    /** Les notifications du destinataire, lues ou non, les plus récentes d'abord. */
    List<NotificationRecue> findByDestinataire(UUID destinataireId);

    long countNonLues(UUID destinataireId);
}
