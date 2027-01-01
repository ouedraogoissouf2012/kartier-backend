package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.litige.ActeurLitige;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.infrastructure.persistence.entity.LitigeEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface LitigeJpaRepository extends JpaRepository<LitigeEntity, UUID> {

    /** Le plus récent d'abord ; l'identifiant départage deux litiges de même date, pour un ordre stable. */
    List<LitigeEntity> findByDemandeIdOrderByOuvertLeDescIdDesc(UUID demandeId);

    /**
     * Première page de la file d'examen : le plus ancien ouvert d'abord ; l'identifiant départage deux litiges de même
     * date, pour un ordre total (#32, ADR 0013).
     */
    @Query("SELECT l FROM LitigeEntity l WHERE l.statut IN :statuts ORDER BY l.ouvertLe ASC, l.id ASC")
    List<LitigeEntity> findFile(@Param("statuts") Collection<StatutLitige> statuts, Limit limite);

    /** Page suivante de {@link #findFile} : les litiges strictement après la position (date, id). */
    @Query("""
        SELECT l FROM LitigeEntity l
        WHERE l.statut IN :statuts
          AND l.ouvertLe >= :date AND (l.ouvertLe > :date OR (l.ouvertLe = :date AND l.id > :id))
        ORDER BY l.ouvertLe ASC, l.id ASC
        """)
    List<LitigeEntity> findFileApres(@Param("statuts") Collection<StatutLitige> statuts, @Param("date") LocalDateTime date,
                                     @Param("id") UUID id, Limit limite);

    /**
     * Transition atomique : n'écrit que si le litige est encore au statut {@code statutLu} en base. Sous PostgreSQL
     * (READ COMMITTED), une requête concurrente qui a déjà modifié le litige l'a verrouillé ; celle-ci attend son
     * commit, réévalue la condition sur la ligne à jour et ne modifie rien : 0 ligne, donc conflit, jamais
     * d'écrasement. Les colonnes figées à l'ouverture ne sont pas réécrites.
     *
     * @return le nombre de lignes modifiées (0 ou 1)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE LitigeEntity l
        SET l.statut = :statut,
            l.mediationLe = :mediationLe, l.mediationDemandeePar = :mediationDemandeePar,
            l.arbitrageLe = :arbitrageLe, l.arbitrageDemandePar = :arbitrageDemandePar,
            l.closLe = :closLe,
            l.enFaveurDe = :enFaveurDe, l.partPrestatairePourcent = :partPrestatairePourcent,
            l.motivation = :motivation, l.decidePar = :decidePar
        WHERE l.id = :id AND l.statut = :statutLu
        """)
    int enregistrerSiStatut(@Param("id") UUID id,
                            @Param("statutLu") StatutLitige statutLu,
                            @Param("statut") StatutLitige statut,
                            @Param("mediationLe") LocalDateTime mediationLe,
                            @Param("mediationDemandeePar") ActeurLitige mediationDemandeePar,
                            @Param("arbitrageLe") LocalDateTime arbitrageLe,
                            @Param("arbitrageDemandePar") ActeurLitige arbitrageDemandePar,
                            @Param("closLe") LocalDateTime closLe,
                            @Param("enFaveurDe") BeneficiaireDecision enFaveurDe,
                            @Param("partPrestatairePourcent") Short partPrestatairePourcent,
                            @Param("motivation") String motivation,
                            @Param("decidePar") UUID decidePar);

    /**
     * Bilan des litiges d'un prestataire (Trust Score), en une requête. Une demande compte si un litige y est tranché,
     * ou si elle est terminée au plus tard à {@code clotureAuPlusTard} sans litige non retiré. La jointure ne retient
     * que le litige non retiré de la demande, unique (index {@code ux_disputes_un_seul_non_retire_par_demande}) : aucune
     * demande n'est comptée deux fois.
     */
    @Query(value = """
        SELECT COUNT(*) AS prestations,
               COALESCE(SUM(CASE WHEN l.statut = 'RESOLVED' THEN 100 - l.part_prestataire_pourcent ELSE 0 END), 0) AS pertes
        FROM demandes d
        LEFT JOIN disputes l ON l.demande_id = d.id AND l.statut <> 'CLOSED'
        WHERE d.prestataire_id = :prestataireId
          AND (l.statut = 'RESOLVED'
               OR (l.id IS NULL AND d.statut = 'TERMINEE' AND d.updated_at <= :clotureAuPlusTard))
        """, nativeQuery = true)
    BilanLitigesLigne bilanPourPrestataire(@Param("prestataireId") UUID prestataireId,
                                           @Param("clotureAuPlusTard") LocalDateTime clotureAuPlusTard);

    /**
     * {@link #bilanPourPrestataire} pour plusieurs prestataires en une requête (recherche classée, #13), mêmes
     * définitions, groupé par prestataire. Un prestataire sans prestation dont l'issue est connue n'a pas de ligne.
     * {@code SourcesMatchingParLotIT} vérifie que chaque ligne est exactement le bilan de la lecture unitaire.
     */
    @Query(value = """
        SELECT d.prestataire_id AS prestataireId,
               COUNT(*) AS prestations,
               COALESCE(SUM(CASE WHEN l.statut = 'RESOLVED' THEN 100 - l.part_prestataire_pourcent ELSE 0 END), 0) AS pertes
        FROM demandes d
        LEFT JOIN disputes l ON l.demande_id = d.id AND l.statut <> 'CLOSED'
        WHERE d.prestataire_id IN (:prestataireIds)
          AND (l.statut = 'RESOLVED'
               OR (l.id IS NULL AND d.statut = 'TERMINEE' AND d.updated_at <= :clotureAuPlusTard))
        GROUP BY d.prestataire_id
        """, nativeQuery = true)
    List<BilanLitigesParPrestataire> bilanPourPrestataires(@Param("prestataireIds") Collection<UUID> prestataireIds,
                                                           @Param("clotureAuPlusTard") LocalDateTime clotureAuPlusTard);

    /** Ligne de {@link #bilanPourPrestataire}. */
    interface BilanLitigesLigne {
        long getPrestations();

        long getPertes();
    }

    /** Ligne de {@link #bilanPourPrestataires}. */
    interface BilanLitigesParPrestataire extends BilanLitigesLigne {
        UUID getPrestataireId();
    }
}
