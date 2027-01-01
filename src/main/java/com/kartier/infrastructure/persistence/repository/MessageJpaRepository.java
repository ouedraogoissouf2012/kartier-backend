package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.MessageEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageJpaRepository extends JpaRepository<MessageEntity, UUID> {

    /**
     * Sélection commune des lectures d'un message (#31) : l'entité et le nom de son auteur, dans la même instruction SQL,
     * par une sous-requête scalaire sur la clé primaire de {@code users}. Avant #31, l'adapter lisait l'auteur de chaque
     * message à part. Un auteur absent donnerait un nom {@code null} ; la clé étrangère de {@code messages} l'interdit.
     */
    String AVEC_AUTEUR = """
        SELECT new com.kartier.infrastructure.persistence.repository.MessageAvecAuteur(m,
            (SELECT u.nom FROM UserEntity u WHERE u.id = m.auteurId))
        FROM MessageEntity m
        """;

    @Query(AVEC_AUTEUR + "WHERE m.id = :id")
    Optional<MessageAvecAuteur> findAvecAuteurById(@Param("id") UUID id);

    /**
     * Première page de l'historique d'une conversation : les messages les plus récents, et le nom de leur auteur
     * ({@link #AVEC_AUTEUR}) ; l'identifiant départage deux messages de même date, pour un ordre total (#32, ADR 0013).
     * Avant #32, l'historique était lu du plus ancien au plus récent : sa première page ne montrait jamais les derniers
     * messages d'une conversation de plus de 50 messages.
     */
    @Query(AVEC_AUTEUR + """
        WHERE m.conversationId = :conversationId
        ORDER BY m.createdAt DESC, m.id DESC
        """)
    List<MessageAvecAuteur> findAvecAuteurByConversationId(@Param("conversationId") UUID conversationId, Limit limite);

    /** Page suivante de {@link #findAvecAuteurByConversationId} : les messages qui précèdent la position (date, id). */
    @Query(AVEC_AUTEUR + """
        WHERE m.conversationId = :conversationId
          AND m.createdAt <= :date AND (m.createdAt < :date OR (m.createdAt = :date AND m.id < :id))
        ORDER BY m.createdAt DESC, m.id DESC
        """)
    List<MessageAvecAuteur> findAvecAuteurByConversationIdApres(@Param("conversationId") UUID conversationId,
                                                                @Param("date") LocalDateTime date, @Param("id") UUID id,
                                                                Limit limite);
}
