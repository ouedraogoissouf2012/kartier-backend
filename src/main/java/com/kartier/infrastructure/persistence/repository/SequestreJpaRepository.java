package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.sequestre.MotifCloture;
import com.kartier.domain.model.sequestre.StatutReglement;
import com.kartier.domain.model.sequestre.StatutSequestre;
import com.kartier.infrastructure.persistence.entity.SequestreEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SequestreJpaRepository extends JpaRepository<SequestreEntity, UUID> {

    Optional<SequestreEntity> findByDemandeId(UUID demandeId);

    /** Projection : ne charge pas le séquestre dans le contexte de persistance (il sera lu après le verrou). */
    @Query("SELECT t.demandeId FROM SequestreEntity t WHERE t.id = :id")
    Optional<UUID> findDemandeIdById(@Param("id") UUID id);

    /**
     * Transition atomique d'un séquestre sans ordre de règlement (en attente, détenu ou annulé) : n'écrit que s'il est
     * encore au statut {@code statutLu} en base, sans règlement. Sous PostgreSQL (READ COMMITTED), une opération
     * concurrente qui l'a déjà modifié l'a verrouillé ; celle-ci attend son commit, réévalue la condition sur la ligne à
     * jour et ne modifie rien : 0 ligne, donc conflit, jamais d'écrasement. Les colonnes figées à l'ouverture ne sont
     * pas réécrites.
     *
     * @return le nombre de lignes modifiées (0 ou 1)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE SequestreEntity t
        SET t.statut = :statut,
            t.referenceEncaissement = :referenceEncaissement, t.encaisseLe = :encaisseLe,
            t.motifCloture = :motifCloture, t.closLe = :closLe,
            t.partPrestataireXof = :partPrestataireXof, t.partClientXof = :partClientXof,
            t.litigeId = :litigeId,
            t.reglement = :reglement, t.referenceReglement = :referenceReglement,
            t.reglementTransmisLe = :reglementTransmisLe
        WHERE t.id = :id AND t.statut = :statutLu AND t.reglement IS NULL
        """)
    int enregistrerSiSansReglement(@Param("id") UUID id,
                                   @Param("statutLu") StatutSequestre statutLu,
                                   @Param("statut") StatutSequestre statut,
                                   @Param("referenceEncaissement") String referenceEncaissement,
                                   @Param("encaisseLe") LocalDateTime encaisseLe,
                                   @Param("motifCloture") MotifCloture motifCloture,
                                   @Param("closLe") LocalDateTime closLe,
                                   @Param("partPrestataireXof") Long partPrestataireXof,
                                   @Param("partClientXof") Long partClientXof,
                                   @Param("litigeId") UUID litigeId,
                                   @Param("reglement") StatutReglement reglement,
                                   @Param("referenceReglement") String referenceReglement,
                                   @Param("reglementTransmisLe") LocalDateTime reglementTransmisLe);

    /**
     * Transmission atomique de l'ordre de règlement d'un séquestre réglé : n'écrit que s'il est encore au statut
     * {@code statutLu} et au règlement {@code reglementLu} en base (même garantie que {@link #enregistrerSiSansReglement}).
     * Seules les colonnes du règlement changent : un séquestre réglé est définitif.
     *
     * @return le nombre de lignes modifiées (0 ou 1)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE SequestreEntity t
        SET t.reglement = :reglement, t.referenceReglement = :referenceReglement,
            t.reglementTransmisLe = :reglementTransmisLe
        WHERE t.id = :id AND t.statut = :statutLu AND t.reglement = :reglementLu
        """)
    int enregistrerReglementSi(@Param("id") UUID id,
                               @Param("statutLu") StatutSequestre statutLu,
                               @Param("reglementLu") StatutReglement reglementLu,
                               @Param("reglement") StatutReglement reglement,
                               @Param("referenceReglement") String referenceReglement,
                               @Param("reglementTransmisLe") LocalDateTime reglementTransmisLe);

    /**
     * Présélection de la tâche planifiée (#5), le plus ancien d'abord : chacun de ces cas fait changer le séquestre
     * ({@code Sequestre#regulariser} reste seul juge ; {@code SequestrePersistenceAdapterIT} vérifie que la présélection
     * retient exactement les séquestres que le domaine fait changer) :
     * <ul>
     *   <li>en attente de paiement sur une demande annulée (annulation) ;</li>
     *   <li>fonds détenus avec un litige tranché (décision) ;</li>
     *   <li>fonds détenus sans litige en cours, sur une demande annulée (remboursement) ou terminée au plus tard à
     *       {@code clotureAuPlusTard} (libération automatique).</li>
     * </ul>
     * Servie par {@code idx_transactions_ouverts} (V23) : seuls les séquestres encore ouverts sont parcourus.
     */
    @Query(value = """
        SELECT t.id FROM transactions t
        JOIN demandes d ON d.id = t.demande_id
        WHERE t.statut IN ('PENDING', 'HELD')
          AND ((t.statut = 'PENDING' AND d.statut = 'ANNULEE')
               OR (t.statut = 'HELD'
                   AND (EXISTS (SELECT 1 FROM disputes l WHERE l.demande_id = t.demande_id AND l.statut = 'RESOLVED')
                        OR (NOT EXISTS (SELECT 1 FROM disputes l WHERE l.demande_id = t.demande_id
                                        AND l.statut IN ('OPEN', 'MEDIATION', 'ARBITRATION'))
                            AND (d.statut = 'ANNULEE'
                                 OR (d.statut = 'TERMINEE' AND d.updated_at <= :clotureAuPlusTard))))))
        ORDER BY t.cree_le, t.id
        LIMIT :limite
        """, nativeQuery = true)
    List<UUID> findIdsARegulariser(@Param("clotureAuPlusTard") LocalDateTime clotureAuPlusTard, @Param("limite") int limite);

    /** Ordres de règlement à transmettre, le plus anciennement réglé d'abord ({@code idx_transactions_a_transmettre}). */
    @Query(value = """
        SELECT t.id FROM transactions t
        WHERE t.reglement = 'A_TRANSMETTRE'
        ORDER BY t.clos_le, t.id
        LIMIT :limite
        """, nativeQuery = true)
    List<UUID> findIdsReglementATransmettre(@Param("limite") int limite);
}
