package com.kartier.application.port.in;

import com.kartier.domain.model.NotificationRecue;

import java.util.List;
import java.util.UUID;

/** La boîte de réception in-app d'un utilisateur, les notifications les plus récentes d'abord. */
public interface GetNotificationsRecuesUseCase {
    List<NotificationRecue> execute(UUID destinataireId);
}
