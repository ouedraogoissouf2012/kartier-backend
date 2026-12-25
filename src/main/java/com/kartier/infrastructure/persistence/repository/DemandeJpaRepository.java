package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.StatutDemande;
import com.kartier.infrastructure.persistence.entity.DemandeEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DemandeJpaRepository extends JpaRepository<DemandeEntity, UUID> {

    /**
     * La demande, verrouillée en écriture jusqu'à la fin de la transaction ({@code SELECT … FOR UPDATE}) : les
     * soumissions concurrentes d'évaluations sur une même demande s'exécutent l'une après l'autre (#7).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DemandeEntity d WHERE d.id = :id")
    Optional<DemandeEntity> findVerrouilleeById(@Param("id") UUID id);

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

    /**
     * Nombre de demandes du prestataire dans chaque statut, en une requête (Trust Score, #6). Un statut sans
     * aucune demande n'a pas de ligne.
     */
    @Query("""
        SELECT d.statut AS statut, COUNT(d) AS nombre
        FROM DemandeEntity d
        WHERE d.prestataireId = :prestataireId
        GROUP BY d.statut
        """)
    List<NombreParStatut> compterParStatutPourPrestataire(@Param("prestataireId") UUID prestataireId);

    /** Ligne de {@link #compterParStatutPourPrestataire}. */
    interface NombreParStatut {
        StatutDemande getStatut();

        long getNombre();
    }
}
