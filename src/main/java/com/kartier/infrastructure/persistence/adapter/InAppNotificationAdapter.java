package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.NotificationPort;
import com.kartier.domain.model.Notification;
import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Canal in-app : la notification est enregistrée, non lue, dans la boîte du destinataire. */
@Component
@RequiredArgsConstructor
public class InAppNotificationAdapter implements NotificationPort {

    private final NotificationJpaRepository repository;

    @Override
    public void send(Notification notification) {
        repository.save(NotificationEntity.builder()
            .userId(notification.destinataireId())
            .titre(notification.titre())
            .message(notification.message())
            .build());
    }
}
