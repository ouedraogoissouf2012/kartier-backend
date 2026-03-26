package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.DemandeEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface DemandeJpaRepository extends JpaRepository<DemandeEntity, UUID> {

    @Query("""
        SELECT d FROM DemandeEntity d
        WHERE d.clientId = :clientId
        ORDER BY d.createdAt DESC
        """)
    List<DemandeEntity> findByClientId(@Param("clientId") UUID clientId);

    @Query("""
        SELECT d FROM DemandeEntity d
        WHERE d.prestataireId = :prestataireId
        ORDER BY d.createdAt DESC
        """)
    List<DemandeEntity> findByPrestataireId(@Param("prestataireId") UUID prestataireId);

    long countByPrestataireId(UUID prestataireId);

    long countByPrestataireIdAndStatut(UUID prestataireId, String statut);
}
