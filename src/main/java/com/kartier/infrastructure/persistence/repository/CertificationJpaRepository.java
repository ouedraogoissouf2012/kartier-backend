package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.certification.StatutCertification;
import com.kartier.infrastructure.persistence.entity.CertificationEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface CertificationJpaRepository extends JpaRepository<CertificationEntity, UUID> {

    /**
     * Première page de la file d'un statut : la demande la plus ancienne d'abord ; l'identifiant départage deux dossiers
     * de même date, pour un ordre total (#32, ADR 0013). Servie par {@code idx_certifications_statut} (V28).
     */
    @Query("SELECT c FROM CertificationEntity c WHERE c.statut = :statut ORDER BY c.demandeeLe ASC, c.prestataireId ASC")
    List<CertificationEntity> findFile(@Param("statut") StatutCertification statut, Limit limite);

    /** Page suivante de {@link #findFile} : les dossiers strictement après la position (date, identifiant). */
    @Query("""
        SELECT c FROM CertificationEntity c
        WHERE c.statut = :statut
          AND c.demandeeLe >= :date AND (c.demandeeLe > :date OR (c.demandeeLe = :date AND c.prestataireId > :id))
        ORDER BY c.demandeeLe ASC, c.prestataireId ASC
        """)
    List<CertificationEntity> findFileApres(@Param("statut") StatutCertification statut,
                                            @Param("date") LocalDateTime date, @Param("id") UUID id, Limit limite);

    /**
     * Transition atomique : n'écrit que si le dossier a encore, en base, le statut et la date de demande lus par le use
     * case. La date change à chaque nouvelle demande, donc un aller-retour DEMANDEE → REFUSEE → DEMANDEE est vu. Sous
     * PostgreSQL (READ COMMITTED), une requête concurrente qui a déjà modifié la ligne la verrouille ; celle-ci attend
     * son commit, réévalue la condition sur la ligne à jour et ne modifie rien : 0 ligne, donc conflit.
     *
     * @return le nombre de lignes modifiées (0 ou 1)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE CertificationEntity c
        SET c.statut = :statut, c.demandeeLe = :demandeeLe, c.priseEnRevueLe = :priseEnRevueLe,
            c.priseEnRevuePar = :priseEnRevuePar, c.decideeLe = :decideeLe, c.decideePar = :decideePar,
            c.motifRefus = :motifRefus
        WHERE c.prestataireId = :prestataireId AND c.statut = :statutAvant AND c.demandeeLe = :demandeeLeAvant
        """)
    int remplacerSiInchange(@Param("prestataireId") UUID prestataireId,
                            @Param("statutAvant") StatutCertification statutAvant,
                            @Param("demandeeLeAvant") LocalDateTime demandeeLeAvant,
                            @Param("statut") StatutCertification statut,
                            @Param("demandeeLe") LocalDateTime demandeeLe,
                            @Param("priseEnRevueLe") LocalDateTime priseEnRevueLe,
                            @Param("priseEnRevuePar") UUID priseEnRevuePar,
                            @Param("decideeLe") LocalDateTime decideeLe,
                            @Param("decideePar") UUID decideePar,
                            @Param("motifRefus") String motifRefus);
}
