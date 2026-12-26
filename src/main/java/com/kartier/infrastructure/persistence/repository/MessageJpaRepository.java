package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.MessageEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    @Query(AVEC_AUTEUR + """
        WHERE m.conversationId = :conversationId
        ORDER BY m.createdAt ASC
        """)
    List<MessageAvecAuteur> findAvecAuteurByConversationId(
        @Param("conversationId") UUID conversationId,
        Pageable pageable
    );
}
