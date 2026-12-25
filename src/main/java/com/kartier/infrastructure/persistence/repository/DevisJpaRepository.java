package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.StatutDevis;
import com.kartier.infrastructure.persistence.entity.DevisEntity;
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

    /** Le plus récent d'abord ; l'identifiant départage deux devis de même date, pour un ordre stable. */
    List<DevisEntity> findByDemandeIdOrderByProposeLeDescIdDesc(UUID demandeId);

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
