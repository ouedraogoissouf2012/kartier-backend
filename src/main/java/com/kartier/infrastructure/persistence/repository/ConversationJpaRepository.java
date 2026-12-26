package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.ConversationEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationJpaRepository extends JpaRepository<ConversationEntity, UUID> {

    /**
     * Sélection commune des lectures d'une conversation (#31) : l'entité et les noms de ses deux participants, dans la
     * même instruction SQL, par deux sous-requêtes scalaires sur la clé primaire de {@code users}. Avant #31, l'adapter
     * lisait chaque participant à part : N+1 sur la liste des conversations. Un compte absent donnerait un nom
     * {@code null} ; les clés étrangères de {@code conversations} l'interdisent.
     */
    String AVEC_NOMS = """
        SELECT new com.kartier.infrastructure.persistence.repository.ConversationAvecNoms(c,
            (SELECT cl.nom FROM UserEntity cl WHERE cl.id = c.clientId),
            (SELECT pr.nom FROM UserEntity pr WHERE pr.id = c.prestataireId))
        FROM ConversationEntity c
        """;

    @Query(AVEC_NOMS + """
        WHERE c.clientId = :clientId
          AND c.prestataireId = :prestataireId
          AND (:demandeId IS NULL OR c.demandeId = :demandeId)
        """)
    Optional<ConversationAvecNoms> findExistingAvecNoms(
        @Param("clientId") UUID clientId,
        @Param("prestataireId") UUID prestataireId,
        @Param("demandeId") UUID demandeId
    );

    @Query(AVEC_NOMS + "WHERE c.id = :id")
    Optional<ConversationAvecNoms> findAvecNomsById(@Param("id") UUID id);

    /**
     * Première page des conversations de l'utilisateur, client ou prestataire, et de leurs noms : la plus récente d'abord ;
     * l'identifiant départage deux conversations de même date, pour un ordre total (#32, ADR 0013).
     */
    @Query(AVEC_NOMS + """
        WHERE (c.clientId = :userId OR c.prestataireId = :userId)
        ORDER BY c.createdAt DESC, c.id DESC
        """)
    List<ConversationAvecNoms> findAvecNomsByUserId(@Param("userId") UUID userId, Limit limite);

    /**
     * Page suivante de {@link #findAvecNomsByUserId} : les conversations strictement après la position (date, id). Les
     * parenthèses autour de l'appartenance sont nécessaires : sans elles, {@code AND} lierait la position au seul côté
     * prestataire, et les conversations où l'utilisateur est client reviendraient à chaque page.
     */
    @Query(AVEC_NOMS + """
        WHERE (c.clientId = :userId OR c.prestataireId = :userId)
          AND c.createdAt <= :date AND (c.createdAt < :date OR (c.createdAt = :date AND c.id < :id))
        ORDER BY c.createdAt DESC, c.id DESC
        """)
    List<ConversationAvecNoms> findAvecNomsByUserIdApres(@Param("userId") UUID userId, @Param("date") LocalDateTime date,
                                                         @Param("id") UUID id, Limit limite);
}
