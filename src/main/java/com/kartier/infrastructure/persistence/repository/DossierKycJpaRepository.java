package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
import com.kartier.infrastructure.persistence.entity.DossierKycEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface DossierKycJpaRepository extends JpaRepository<DossierKycEntity, UUID> {

    /**
     * Première page de la file d'un statut : le plus ancien soumis d'abord ; l'identifiant départage deux dossiers de même
     * date, pour un ordre total (#32, ADR 0013). Servie par {@code idx_kyc_dossiers_statut} (V15).
     */
    @Query("SELECT k FROM DossierKycEntity k WHERE k.statut = :statut ORDER BY k.soumisLe ASC, k.prestataireId ASC")
    List<DossierKycEntity> findFile(@Param("statut") StatutKyc statut, Limit limite);

    /** Page suivante de {@link #findFile} : les dossiers strictement après la position (date, identifiant). */
    @Query("""
        SELECT k FROM DossierKycEntity k
        WHERE k.statut = :statut
          AND k.soumisLe >= :date AND (k.soumisLe > :date OR (k.soumisLe = :date AND k.prestataireId > :id))
        ORDER BY k.soumisLe ASC, k.prestataireId ASC
        """)
    List<DossierKycEntity> findFileApres(@Param("statut") StatutKyc statut, @Param("date") LocalDateTime date,
                                         @Param("id") UUID id, Limit limite);

    /**
     * Transition atomique : n'écrit que si le dossier a encore, en base, le statut et la clé lus par le use case.
     * La clé change à chaque soumission, donc un aller-retour PENDING → REJECTED → PENDING est vu. Sous PostgreSQL
     * (READ COMMITTED), une requête concurrente qui a déjà modifié la ligne la verrouille ; celle-ci attend son
     * commit, réévalue la condition sur la ligne à jour et ne modifie rien : 0 ligne, donc conflit.
     *
     * @return le nombre de lignes modifiées (0 ou 1)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE DossierKycEntity d
        SET d.statut = :statut, d.cleDocument = :cleDocument, d.typeDocument = :typeDocument,
            d.soumisLe = :soumisLe, d.decideLe = :decideLe, d.decidePar = :decidePar, d.motifRefus = :motifRefus
        WHERE d.prestataireId = :prestataireId AND d.statut = :statutAvant AND d.cleDocument = :cleAvant
        """)
    int remplacerSiInchange(@Param("prestataireId") UUID prestataireId,
                            @Param("statutAvant") StatutKyc statutAvant,
                            @Param("cleAvant") String cleAvant,
                            @Param("statut") StatutKyc statut,
                            @Param("cleDocument") String cleDocument,
                            @Param("typeDocument") TypeDocumentKyc typeDocument,
                            @Param("soumisLe") LocalDateTime soumisLe,
                            @Param("decideLe") LocalDateTime decideLe,
                            @Param("decidePar") UUID decidePar,
                            @Param("motifRefus") String motifRefus);
}
