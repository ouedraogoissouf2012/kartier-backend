package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.ConversationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationJpaRepository extends JpaRepository<ConversationEntity, UUID> {

    @Query("""
        SELECT c FROM ConversationEntity c
        WHERE c.clientId = :clientId
          AND c.prestataireId = :prestataireId
          AND (:demandeId IS NULL OR c.demandeId = :demandeId)
        """)
    Optional<ConversationEntity> findExisting(
        @Param("clientId") UUID clientId,
        @Param("prestataireId") UUID prestataireId,
        @Param("demandeId") UUID demandeId
    );

    @Query("""
        SELECT c FROM ConversationEntity c
        WHERE c.clientId = :userId OR c.prestataireId = :userId
        ORDER BY c.createdAt DESC
        """)
    List<ConversationEntity> findByUserId(@Param("userId") UUID userId);
}
