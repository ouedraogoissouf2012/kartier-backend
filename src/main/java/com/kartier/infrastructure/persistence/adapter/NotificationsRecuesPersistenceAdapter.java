package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadNotificationsRecuesPort;
import com.kartier.application.port.out.MarkNotificationsLuesPort;
import com.kartier.domain.model.NotificationRecue;
import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** Boîte de réception in-app, lue et mise à jour dans la table {@code notifications}. */
@Component
@RequiredArgsConstructor
public class NotificationsRecuesPersistenceAdapter implements LoadNotificationsRecuesPort, MarkNotificationsLuesPort {

    private final NotificationJpaRepository repository;

    @Override
    public List<NotificationRecue> findByDestinataire(UUID destinataireId) {
        return repository.findByUserIdOrderByCreatedAtDesc(destinataireId).stream()
            .map(NotificationsRecuesPersistenceAdapter::toDomain)
            .toList();
    }

    @Override
    public long countNonLues(UUID destinataireId) {
        return repository.countByUserIdAndLueFalse(destinataireId);
    }

    @Override
    public void marquerToutesLues(UUID destinataireId) {
        repository.marquerToutesLues(destinataireId);
    }

    private static NotificationRecue toDomain(NotificationEntity e) {
        return new NotificationRecue(e.getId(), e.getTitre(), e.getMessage(), e.isLue(), e.getCreatedAt());
    }
}
