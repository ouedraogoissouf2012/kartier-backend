package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface NotificationJpaRepository extends JpaRepository<NotificationEntity, UUID> {

    /**
     * Première page de la boîte de réception : la notification la plus récente d'abord ; l'identifiant départage deux
     * notifications de même date, pour un ordre total (#32, ADR 0013).
     */
    @Query("SELECT n FROM NotificationEntity n WHERE n.userId = :userId ORDER BY n.createdAt DESC, n.id DESC")
    List<NotificationEntity> findRecues(@Param("userId") UUID userId, Limit limite);

    /** Page suivante de {@link #findRecues} : les notifications strictement après la position (date, id). */
    @Query("""
        SELECT n FROM NotificationEntity n
        WHERE n.userId = :userId
          AND n.createdAt <= :date AND (n.createdAt < :date OR (n.createdAt = :date AND n.id < :id))
        ORDER BY n.createdAt DESC, n.id DESC
        """)
    List<NotificationEntity> findRecuesApres(@Param("userId") UUID userId, @Param("date") LocalDateTime date,
                                             @Param("id") UUID id, Limit limite);

    /**
     * File d'escalade (#39) : les notifications non lues, dans la fenêtre d'escalade, dont tous les canaux n'ont pas
     * été tentés ; la plus ancienne d'abord. Présélection seulement : {@code EscaladeNotification} tranche ensuite
     * sur l'état complet, préférences comprises. Servie par {@code idx_notifications_a_escalader} (V29).
     *
     * @param canaux nombre de canaux de la cascade, donné par {@code CanalNotification.escalades()} : une notification
     *               qui les a tous tentés sort de la file sans qu'il faille lire ses envois
     */
    @Query("""
        SELECT n.id FROM NotificationEntity n
        WHERE n.lue = false
          AND n.createdAt <= :maintenant
          AND n.createdAt >= :depuis
          AND (SELECT COUNT(e) FROM EnvoiNotificationEntity e WHERE e.cle.notificationId = n.id) < :canaux
        ORDER BY n.createdAt ASC, n.id ASC
        """)
    List<UUID> findAEscalader(@Param("maintenant") LocalDateTime maintenant, @Param("depuis") LocalDateTime depuis,
                              @Param("canaux") long canaux, Limit limite);

    long countByUserIdAndLueFalse(UUID userId);

    /** Le drapeau et sa date ensemble : la contrainte {@code ck_notification_lue} de V29 refuse l'un sans l'autre. */
    @Modifying
    @Query("UPDATE NotificationEntity n SET n.lue = true, n.lueLe = :le WHERE n.userId = :userId AND n.lue = false")
    void marquerToutesLues(@Param("userId") UUID userId, @Param("le") LocalDateTime le);
}
