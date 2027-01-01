package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.EvaluationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Évaluations. Toute lecture des évaluations <em>reçues</em> (profil public, Trust Score) ne retient que celles
 * révélées à l'instant de lecture ({@code revealedAt <= :instant}, #7) : aucune lecture non filtrée n'est offerte
 * ({@code EvaluationJpaRepositoryRequetesTest}). Les index {@code idx_evaluations_evalue_revelation} et
 * {@code uk_evaluations_demande_evaluateur} (V14) servent ces requêtes.
 *
 * <p>Seule exception, hors de cette interface : les collaborations de la recherche classée (#13,
 * {@code DemandeJpaRepository#compterCollaborationsReussies}) lisent la note qu'un client a <em>lui-même</em> donnée,
 * révélée ou non ; le double aveugle protège l'autre partie, pas l'auteur de sa propre note.
 */
public interface EvaluationJpaRepository extends JpaRepository<EvaluationEntity, UUID> {

    /** Toutes les évaluations d'une demande, révélées ou non : la revue décide de ce que chacun en voit. */
    List<EvaluationEntity> findByDemandeId(UUID demandeId);

    /**
     * Évaluations reçues et révélées du profil public, la plus récente d'abord, avec le nom de chaque évaluateur lu dans
     * la même instruction SQL par une sous-requête scalaire sur la clé primaire de {@code users} (#31 : avant, une lecture
     * par évaluateur). Un évaluateur absent donnerait un nom {@code null} ; la clé étrangère l'interdit.
     */
    @Query("""
        SELECT new com.kartier.infrastructure.persistence.repository.EvaluationAvecEvaluateur(e,
            (SELECT u.nom FROM UserEntity u WHERE u.id = e.evaluateurId))
        FROM EvaluationEntity e
        WHERE e.evalueId = :evalueId AND e.revealedAt <= :instant
        ORDER BY e.createdAt DESC
        """)
    List<EvaluationAvecEvaluateur> findReveleesRecues(@Param("evalueId") UUID evalueId, @Param("instant") LocalDateTime instant);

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

    /**
     * {@link #cumulerNotesRecues} pour plusieurs évalués en une requête (recherche classée, #13), même filtre de
     * révélation. Une ligne par évalué qui a au moins une note révélée ; aucune pour les autres.
     */
    @Query("""
        SELECT e.evalueId AS evalueId, COUNT(e) AS nombre, SUM(e.note) AS sommeNotes
        FROM EvaluationEntity e WHERE e.evalueId IN :evalueIds AND e.revealedAt <= :instant
        GROUP BY e.evalueId
        """)
    List<CumulNotesParEvalue> cumulerNotesRecuesParLot(@Param("evalueIds") Collection<UUID> evalueIds,
                                                       @Param("instant") LocalDateTime instant);

    /** Fixe la date de révélation d'une évaluation ; renvoie le nombre de lignes modifiées (0 ou 1). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE EvaluationEntity e SET e.revealedAt = :instant WHERE e.id = :id")
    int reveler(@Param("id") UUID id, @Param("instant") LocalDateTime instant);

    /** Projection de {@link #cumulerNotesRecues}. */
    interface CumulNotes {
        long getNombre();

        long getSommeNotes();
    }

    /** Ligne de {@link #cumulerNotesRecuesParLot}. */
    interface CumulNotesParEvalue extends CumulNotes {
        UUID getEvalueId();
    }
}
