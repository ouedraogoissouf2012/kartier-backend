package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.SessionVideoEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface SessionVideoJpaRepository extends JpaRepository<SessionVideoEntity, UUID> {

    /** Journal d'une demande, de la plus récente à la plus ancienne. Servi par {@code idx_sessions_video_demande}. */
    @Query("""
        SELECT s FROM SessionVideoEntity s
        WHERE s.demandeId = :demandeId
        ORDER BY s.proposeeLe DESC, s.id DESC
        """)
    List<SessionVideoEntity> findJournal(@Param("demandeId") UUID demandeId);

    /**
     * Les sessions de la demande qui ne sont pas closes : PROPOSEE ou EN_COURS. L'expiration d'une proposition, qui
     * dépend de l'heure courante, est tranchée par le domaine sur ce résultat — pas ici, parce qu'une comparaison à
     * {@code NOW()} en base et une comparaison à l'horloge de l'application pourraient se contredire.
     */
    @Query("""
        SELECT s FROM SessionVideoEntity s
        WHERE s.demandeId = :demandeId AND s.statut IN ('PROPOSEE', 'EN_COURS')
        ORDER BY s.proposeeLe DESC, s.id DESC
        """)
    List<SessionVideoEntity> findNonCloses(@Param("demandeId") UUID demandeId);

    /**
     * Transition atomique : n'écrit que si la session a encore, en base, le statut lu par le use case. Sous
     * PostgreSQL (READ COMMITTED), une requête concurrente qui a déjà modifié la ligne la verrouille ; celle-ci
     * attend son commit, réévalue la condition sur la ligne à jour et ne modifie rien : 0 ligne, donc conflit.
     *
     * @return le nombre de lignes modifiées (0 ou 1)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE SessionVideoEntity s
        SET s.statut = :statut, s.rejointeLe = :rejointeLe, s.closeLe = :closeLe
        WHERE s.id = :id AND s.statut = :statutAvant
        """)
    int remplacerSiInchange(@Param("id") UUID id, @Param("statutAvant") String statutAvant,
                            @Param("statut") String statut, @Param("rejointeLe") LocalDateTime rejointeLe,
                            @Param("closeLe") LocalDateTime closeLe);
}
