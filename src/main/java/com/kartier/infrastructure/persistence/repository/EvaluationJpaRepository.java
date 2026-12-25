package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.EvaluationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface EvaluationJpaRepository extends JpaRepository<EvaluationEntity, UUID> {

    List<EvaluationEntity> findByEvalueIdOrderByCreatedAtDesc(UUID evalueId);

    @Query("SELECT AVG(e.note) FROM EvaluationEntity e WHERE e.evalueId = :id")
    Double findNoteMoyenne(@Param("id") UUID evalueId);

    long countByEvalueId(UUID evalueId);

    /**
     * Nombre d'évaluations reçues et somme de leurs notes, en une requête (Trust Score, #6). Un agrégat sans
     * GROUP BY renvoie toujours une ligne : 0 et 0 (grâce au COALESCE) pour qui n'a reçu aucune évaluation.
     */
    @Query("""
        SELECT COUNT(e) AS nombre, COALESCE(SUM(e.note), 0) AS sommeNotes
        FROM EvaluationEntity e
        WHERE e.evalueId = :evalueId
        """)
    CumulNotes cumulerNotesRecues(@Param("evalueId") UUID evalueId);

    /** Projection de {@link #cumulerNotesRecues}. */
    interface CumulNotes {
        long getNombre();

        long getSommeNotes();
    }
}
