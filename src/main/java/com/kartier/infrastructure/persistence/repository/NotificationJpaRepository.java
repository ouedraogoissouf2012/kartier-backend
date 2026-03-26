package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface NotificationJpaRepository extends JpaRepository<NotificationEntity, UUID> {

    List<NotificationEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);

    long countByUserIdAndLueFalse(UUID userId);

    @Modifying
    @Query("UPDATE NotificationEntity n SET n.lue = true WHERE n.userId = :userId AND n.lue = false")
    void marquerToutesLues(@Param("userId") UUID userId);
}
