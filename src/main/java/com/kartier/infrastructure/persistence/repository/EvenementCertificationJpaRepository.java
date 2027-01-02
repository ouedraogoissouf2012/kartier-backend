package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.EvenementCertificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface EvenementCertificationJpaRepository extends JpaRepository<EvenementCertificationEntity, UUID> {

    /**
     * L'historique complet d'un dossier, de l'action la plus ancienne à la plus récente ; l'identifiant départage deux
     * actions de même date, pour un ordre total. Servi par {@code idx_certification_historique_dossier} (V28).
     *
     * <p>Non paginé, à la différence des listes de #32 : un dossier accumule au plus quelques actions par demande, et
     * l'administrateur les lit toutes d'un coup pour décider. Si un dossier devait un jour en porter des centaines,
     * c'est le délai entre deux demandes ({@code Certification.DELAI_NOUVELLE_DEMANDE}) qu'il faudrait revoir.
     */
    @Query("""
        SELECT e FROM EvenementCertificationEntity e
        WHERE e.prestataireId = :prestataireId
        ORDER BY e.survenuLe ASC, e.id ASC
        """)
    List<EvenementCertificationEntity> findHistorique(@Param("prestataireId") UUID prestataireId);
}
