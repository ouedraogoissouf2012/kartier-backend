package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.StatutDemande;
import com.kartier.infrastructure.persistence.entity.DemandeEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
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

    /**
     * {@link #compterParStatutPourPrestataire} pour plusieurs prestataires en une requête (recherche classée, #13). Un
     * couple (prestataire, statut) sans aucune demande n'a pas de ligne. Servie par {@code idx_demandes_prestataire} (V4) :
     * 15 540 demandes de 259 prestataires agrégées en 6 à 11 ms (mesure de la PR #13) ; un index composite
     * (prestataire, statut) n'a rien apporté de mesurable.
     */
    @Query("""
        SELECT d.prestataireId AS prestataireId, d.statut AS statut, COUNT(d) AS nombre
        FROM DemandeEntity d
        WHERE d.prestataireId IN :prestataireIds
        GROUP BY d.prestataireId, d.statut
        """)
    List<NombreParPrestataireEtStatut> compterParStatutPourPrestataires(@Param("prestataireIds") Collection<UUID> prestataireIds);

    /**
     * Collaborations réussies entre un client et plusieurs prestataires, en une requête (recherche classée, #13) :
     * leurs demandes au statut {@code terminee} que ce client n'a pas notées sous {@code noteMinimale}. La note lue est
     * celle du client lui-même, révélée ou non (voir {@link EvaluationJpaRepository}). Un prestataire sans
     * collaboration n'a pas de ligne.
     */
    @Query("""
        SELECT d.prestataireId AS prestataireId, COUNT(d) AS nombre
        FROM DemandeEntity d
        WHERE d.clientId = :clientId
          AND d.statut = :terminee
          AND d.prestataireId IN :prestataireIds
          AND NOT EXISTS (
              SELECT e.id FROM EvaluationEntity e
              WHERE e.demandeId = d.id AND e.evaluateurId = :clientId AND e.note < :noteMinimale)
        GROUP BY d.prestataireId
        """)
    List<NombreParPrestataire> compterCollaborationsReussies(@Param("clientId") UUID clientId,
                                                             @Param("prestataireIds") Collection<UUID> prestataireIds,
                                                             @Param("terminee") StatutDemande terminee,
                                                             @Param("noteMinimale") short noteMinimale);

    /** Ligne de {@link #compterParStatutPourPrestataire}. */
    interface NombreParStatut {
        StatutDemande getStatut();

        long getNombre();
    }

    /** Ligne de {@link #compterParStatutPourPrestataires}. */
    interface NombreParPrestataireEtStatut extends NombreParStatut {
        UUID getPrestataireId();
    }

    /** Ligne de {@link #compterCollaborationsReussies}. */
    interface NombreParPrestataire {
        UUID getPrestataireId();

        long getNombre();
    }
}
