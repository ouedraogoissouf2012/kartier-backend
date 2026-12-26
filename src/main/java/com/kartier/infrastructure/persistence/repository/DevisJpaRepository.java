package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.StatutDevis;
import com.kartier.infrastructure.persistence.entity.DevisEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DevisJpaRepository extends JpaRepository<DevisEntity, UUID> {

    Optional<DevisEntity> findByDemandeIdAndStatutIn(UUID demandeId, Collection<StatutDevis> statuts);

    /**
     * Première page de l'historique des devis d'une demande : le plus récent d'abord ; l'identifiant départage deux devis
     * de même date, pour un ordre total (#32, ADR 0013). Servie par {@code idx_devis_demande} (V13).
     */
    @Query("SELECT v FROM DevisEntity v WHERE v.demandeId = :demandeId ORDER BY v.proposeLe DESC, v.id DESC")
    List<DevisEntity> findHistorique(@Param("demandeId") UUID demandeId, Limit limite);

    /** Page suivante de {@link #findHistorique} : les devis strictement après la position (date, id). */
    @Query("""
        SELECT v FROM DevisEntity v
        WHERE v.demandeId = :demandeId
          AND v.proposeLe <= :date AND (v.proposeLe < :date OR (v.proposeLe = :date AND v.id < :id))
        ORDER BY v.proposeLe DESC, v.id DESC
        """)
    List<DevisEntity> findHistoriqueApres(@Param("demandeId") UUID demandeId, @Param("date") LocalDateTime date,
                                          @Param("id") UUID id, Limit limite);

    /**
     * Clôture atomique : n'écrit que si le devis est encore {@code PROPOSE} en base. Sous PostgreSQL (READ COMMITTED),
     * une requête concurrente qui a déjà clos le devis l'a verrouillé ; celle-ci attend son commit, réévalue la
     * condition sur la ligne à jour et ne modifie rien : 0 ligne, donc conflit, jamais d'écrasement.
     *
     * @return le nombre de lignes modifiées (0 ou 1)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE DevisEntity d
        SET d.statut = :statut, d.clotureLe = :clotureLe
        WHERE d.id = :id AND d.statut = com.kartier.domain.model.StatutDevis.PROPOSE
        """)
    int cloturerSiPropose(@Param("id") UUID id,
                          @Param("statut") StatutDevis statut,
                          @Param("clotureLe") LocalDateTime clotureLe);
}
