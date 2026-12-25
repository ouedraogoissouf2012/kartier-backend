package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.EvaluationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Évaluations. Toute lecture des évaluations <em>reçues</em> (profil public, Trust Score) ne retient que celles
 * révélées à l'instant de lecture ({@code revealedAt <= :instant}, #7) : aucune lecture non filtrée n'est offerte
 * ({@code EvaluationJpaRepositoryRequetesTest}). Les index {@code idx_evaluations_evalue_revelation} et
 * {@code uk_evaluations_demande_evaluateur} (V14) servent ces requêtes.
 */
public interface EvaluationJpaRepository extends JpaRepository<EvaluationEntity, UUID> {

    /** Toutes les évaluations d'une demande, révélées ou non : la revue décide de ce que chacun en voit. */
    List<EvaluationEntity> findByDemandeId(UUID demandeId);

    @Query("""
        SELECT e FROM EvaluationEntity e
        WHERE e.evalueId = :evalueId AND e.revealedAt <= :instant
        ORDER BY e.createdAt DESC
        """)
    List<EvaluationEntity> findReveleesRecues(@Param("evalueId") UUID evalueId, @Param("instant") LocalDateTime instant);

    @Query("""
        SELECT AVG(e.note) FROM EvaluationEntity e
        WHERE e.evalueId = :evalueId AND e.revealedAt <= :instant
        """)
    Double noteMoyenneRevelee(@Param("evalueId") UUID evalueId, @Param("instant") LocalDateTime instant);

    @Query("""
        SELECT COUNT(e) FROM EvaluationEntity e
        WHERE e.evalueId = :evalueId AND e.revealedAt <= :instant
        """)
    long compterReveleesRecues(@Param("evalueId") UUID evalueId, @Param("instant") LocalDateTime instant);

    /**
     * Nombre d'évaluations reçues et révélées, et somme de leurs notes, en une requête (Trust Score, #6 et #7). Un
     * agrégat sans GROUP BY renvoie toujours une ligne : 0 et 0 (grâce au COALESCE) pour qui n'en a aucune.
     */
    @Query("""
        SELECT COUNT(e) AS nombre, COALESCE(SUM(e.note), 0) AS sommeNotes
        FROM EvaluationEntity e WHERE e.evalueId = :evalueId AND e.revealedAt <= :instant
        """)
    CumulNotes cumulerNotesRecues(@Param("evalueId") UUID evalueId, @Param("instant") LocalDateTime instant);

    /** Fixe la date de révélation d'une évaluation ; renvoie le nombre de lignes modifiées (0 ou 1). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE EvaluationEntity e SET e.revealedAt = :instant WHERE e.id = :id")
    int reveler(@Param("id") UUID id, @Param("instant") LocalDateTime instant);

    /** Projection de {@link #cumulerNotesRecues}. */
    interface CumulNotes {
        long getNombre();

        long getSommeNotes();
    }
}
