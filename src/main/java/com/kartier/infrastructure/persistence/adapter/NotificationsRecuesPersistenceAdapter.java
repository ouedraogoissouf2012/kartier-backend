package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadNotificationsRecuesPort;
import com.kartier.application.port.out.MarkNotificationsLuesPort;
import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Boîte de réception in-app, lue et mise à jour dans la table {@code notifications}. */
@Component
@RequiredArgsConstructor
public class NotificationsRecuesPersistenceAdapter implements LoadNotificationsRecuesPort, MarkNotificationsLuesPort {

    private final NotificationJpaRepository repository;

    @Override
    public Tranche<NotificationRecue> findByDestinataire(UUID destinataireId, Pagination pagination) {
        List<NotificationEntity> lues = pagination.curseur()
            .map(apres -> repository.findRecuesApres(destinataireId, apres.date(), apres.id(), Tranches.limite(pagination)))
            .orElseGet(() -> repository.findRecues(destinataireId, Tranches.limite(pagination)));
        return Tranches.de(lues, pagination, lue -> new Curseur(lue.getCreatedAt(), lue.getId()),
            NotificationsRecuesPersistenceAdapter::toDomain);
    }

    @Override
    public long countNonLues(UUID destinataireId) {
        return repository.countByUserIdAndLueFalse(destinataireId);
    }

    @Override
    public void marquerToutesLues(UUID destinataireId, LocalDateTime le) {
        repository.marquerToutesLues(destinataireId, le);
    }

    private static NotificationRecue toDomain(NotificationEntity e) {
        return new NotificationRecue(e.getId(), e.getTitre(), e.getMessage(), e.isLue(), e.getCreatedAt());
    }
}
