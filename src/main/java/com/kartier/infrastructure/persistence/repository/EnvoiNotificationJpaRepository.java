package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.infrastructure.persistence.entity.EnvoiNotificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface EnvoiNotificationJpaRepository extends JpaRepository<EnvoiNotificationEntity, EnvoiNotificationEntity.Cle> {

    /** Les canaux déjà tentés pour cette notification, quelle qu'ait été l'issue. */
    @Query("SELECT e.cle.canal FROM EnvoiNotificationEntity e WHERE e.cle.notificationId = :notificationId")
    List<CanalNotification> canauxTentes(@Param("notificationId") UUID notificationId);

    /**
     * Réserve la tentative de ce canal : insère la ligne, ou ne fait rien si elle existe déjà.
     *
     * <p>{@code ON CONFLICT DO NOTHING} plutôt qu'une insertion JPA dont on rattraperait la violation, pour deux
     * raisons mesurées (#39) :
     * <ul>
     *   <li>Spring Data décide d'insérer ou de fusionner d'après l'identifiant ; avec une clé composite fournie, il
     *       <b>fusionne</b> — la seconde réservation écrasait silencieusement la première au lieu de buter sur la
     *       clé primaire ;</li>
     *   <li>rattraper une violation d'intégrité ne suffit pas : la transaction est alors marquée
     *       <i>rollback-only</i>, et sa validation échoue plus loin ({@code UnexpectedRollbackException}).</li>
     * </ul>
     * Ici aucune exception n'est levée, la ligne n'est insérée qu'une fois, et c'est PostgreSQL qui départage deux
     * instances concurrentes.
     *
     * @return 1 si la réservation vient d'être posée, 0 si elle l'était déjà
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
        INSERT INTO notification_envois (notification_id, canal, tente_le)
        VALUES (:notificationId, :canal, :tenteLe)
        ON CONFLICT (notification_id, canal) DO NOTHING
        """, nativeQuery = true)
    int reserver(@Param("notificationId") UUID notificationId, @Param("canal") String canal,
                 @Param("tenteLe") LocalDateTime tenteLe);

    /** Complète une tentative réservée : seules l'issue et son détail changent, jamais la date de réservation. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE EnvoiNotificationEntity e
        SET e.issue = :issue, e.detail = :detail
        WHERE e.cle.notificationId = :notificationId AND e.cle.canal = :canal
        """)
    int noterIssue(@Param("notificationId") UUID notificationId, @Param("canal") CanalNotification canal,
                   @Param("issue") String issue, @Param("detail") String detail);
}
