package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.infrastructure.persistence.entity.DemandeEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DemandeJpaRepository extends JpaRepository<DemandeEntity, UUID> {

    /**
     * Sélection commune des lectures d'une demande (#31) : l'entité et les noms de ses deux participants, dans la même
     * instruction SQL, par deux sous-requêtes scalaires sur la clé primaire de {@code users}. Avant #31, l'adapter lisait
     * chaque participant à part : deux lectures de plus par demande chargée, N+1 sur les listes.
     *
     * <p>Des sous-requêtes et non des jointures : la clause {@code FROM} ne contient que {@code demandes}, si bien que
     * {@link #findVerrouilleeAvecNomsById} reste une seule instruction ({@code … for no key update}) qui ne verrouille que la
     * ligne de la demande, jamais celles des comptes dont les noms sont lus. Avec des jointures, Hibernate verrouille après
     * coup (« follow-on locking ») : lecture sans verrou, puis {@code select id from demandes … for update} ; l'état lu
     * précéderait le verrou (mesuré : {@code DemandePersistenceAdapterIT}, ADR 0012). Un compte absent donnerait un nom
     * {@code null} ; les clés étrangères de {@code demandes} l'interdisent.
     */
    String AVEC_NOMS = """
        SELECT new com.kartier.infrastructure.persistence.repository.DemandeAvecNoms(d,
            (SELECT c.nom FROM UserEntity c WHERE c.id = d.clientId),
            (SELECT p.nom FROM UserEntity p WHERE p.id = d.prestataireId))
        FROM DemandeEntity d
        """;

    /** La demande et ses noms ({@link #AVEC_NOMS}), sans verrou. */
    @Query(AVEC_NOMS + "WHERE d.id = :id")
    Optional<DemandeAvecNoms> findAvecNomsById(@Param("id") UUID id);

    /**
     * La demande et ses noms ({@link #AVEC_NOMS}), verrouillée en écriture jusqu'à la fin de la transaction
     * ({@code SELECT … FOR UPDATE}) : les soumissions concurrentes d'évaluations sur une même demande s'exécutent l'une
     * après l'autre (#7). Le verrou ne porte que sur la ligne de la demande.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(AVEC_NOMS + "WHERE d.id = :id")
    Optional<DemandeAvecNoms> findVerrouilleeAvecNomsById(@Param("id") UUID id);

    /**
     * Première page des demandes du client et de leurs noms ({@link #AVEC_NOMS}), la plus récente d'abord ; l'identifiant
     * départage deux demandes de même date, pour un ordre total (#32, ADR 0013).
     */
    @Query(AVEC_NOMS + "WHERE d.clientId = :clientId ORDER BY d.createdAt DESC, d.id DESC")
    List<DemandeAvecNoms> findAvecNomsByClientId(@Param("clientId") UUID clientId, Limit limite);

    /** Page suivante de {@link #findAvecNomsByClientId} : les demandes strictement après la position (date, id). */
    @Query(AVEC_NOMS + """
        WHERE d.clientId = :clientId
          AND d.createdAt <= :date AND (d.createdAt < :date OR (d.createdAt = :date AND d.id < :id))
        ORDER BY d.createdAt DESC, d.id DESC
        """)
    List<DemandeAvecNoms> findAvecNomsByClientIdApres(@Param("clientId") UUID clientId, @Param("date") LocalDateTime date,
                                                      @Param("id") UUID id, Limit limite);

    /** Première page des demandes adressées au prestataire et de leurs noms, comme {@link #findAvecNomsByClientId}. */
    @Query(AVEC_NOMS + "WHERE d.prestataireId = :prestataireId ORDER BY d.createdAt DESC, d.id DESC")
    List<DemandeAvecNoms> findAvecNomsByPrestataireId(@Param("prestataireId") UUID prestataireId, Limit limite);

    /** Page suivante de {@link #findAvecNomsByPrestataireId} : les demandes strictement après la position (date, id). */
    @Query(AVEC_NOMS + """
        WHERE d.prestataireId = :prestataireId
          AND d.createdAt <= :date AND (d.createdAt < :date OR (d.createdAt = :date AND d.id < :id))
        ORDER BY d.createdAt DESC, d.id DESC
        """)
    List<DemandeAvecNoms> findAvecNomsByPrestataireIdApres(@Param("prestataireId") UUID prestataireId,
                                                           @Param("date") LocalDateTime date, @Param("id") UUID id,
                                                           Limit limite);

    /**
     * Demandes adressées au prestataire et reçues dans [debut, fin] ({@code debut} {@code null} : sans borne basse), par
     * statut actuel, avec la somme des montants de leur devis au statut {@code accepte} (statistiques du prestataire, #27).
     * Une demande a au plus un devis accepté (index {@code ux_devis_actif_par_demande}, V13) : la jointure externe ne la
     * compte qu'une fois. Un statut sans demande n'a pas de ligne. Servie par {@code idx_demandes_prestataire} (V4) et
     * {@code idx_devis_demande} (V13).
     *
     * <p>Sans début, {@code COALESCE(:debut, d.createdAt)} rend la condition toujours vraie ({@code created_at} est
     * {@code NOT NULL}). Pas de {@code :debut IS NULL OR …} : pgjdbc envoie les dates sans type, et PostgreSQL ne peut pas
     * typer un paramètre seul devant {@code IS NULL} (« could not determine data type of parameter », mesuré) ; dans
     * {@code COALESCE}, il prend le type de la colonne.
     */
    @Query("""
        SELECT d.statut AS statut, COUNT(d) AS nombre, COALESCE(SUM(dv.montantXof), 0L) AS montantDevisAcceptesXof
        FROM DemandeEntity d
        LEFT JOIN DevisEntity dv ON dv.demandeId = d.id AND dv.statut = :accepte
        WHERE d.prestataireId = :prestataireId
          AND d.createdAt >= COALESCE(:debut, d.createdAt)
          AND d.createdAt <= :fin
        GROUP BY d.statut
        """)
    List<RecuesParStatut> compterRecuesParStatut(@Param("prestataireId") UUID prestataireId,
                                                 @Param("debut") LocalDateTime debut,
                                                 @Param("fin") LocalDateTime fin,
                                                 @Param("accepte") StatutDevis accepte);

    /**
     * Nombre de demandes du prestataire dans chaque statut, en une requête (Trust Score, #6). Un statut sans
     * aucune demande n'a pas de ligne.
     */
    @Query("""
        SELECT d.statut AS statut, COUNT(d) AS nombre
        FROM DemandeEntity d
        WHERE d.prestataireId = :prestataireId
        GROUP BY d.statut
        """)
    List<NombreParStatut> compterParStatutPourPrestataire(@Param("prestataireId") UUID prestataireId);

    /**
     * {@link #compterParStatutPourPrestataire} pour plusieurs prestataires en une requête (recherche classée, #13). Un
     * couple (prestataire, statut) sans aucune demande n'a pas de ligne. Servie par {@code idx_demandes_prestataire} (V4) :
     * 15 540 demandes de 259 prestataires agrégées en 6 à 11 ms (mesure de la PR #13) ; un index composite
     * (prestataire, statut) n'a rien apporté de mesurable.
     */
    @Query("""
        SELECT d.prestataireId AS prestataireId, d.statut AS statut, COUNT(d) AS nombre
        FROM DemandeEntity d
        WHERE d.prestataireId IN :prestataireIds
        GROUP BY d.prestataireId, d.statut
        """)
    List<NombreParPrestataireEtStatut> compterParStatutPourPrestataires(@Param("prestataireIds") Collection<UUID> prestataireIds);

    /**
     * Collaborations réussies entre un client et plusieurs prestataires, en une requête (recherche classée, #13) :
     * leurs demandes au statut {@code terminee} que ce client n'a pas notées sous {@code noteMinimale}. La note lue est
     * celle du client lui-même, révélée ou non (voir {@link EvaluationJpaRepository}). Un prestataire sans
     * collaboration n'a pas de ligne.
     */
    @Query("""
        SELECT d.prestataireId AS prestataireId, COUNT(d) AS nombre
        FROM DemandeEntity d
        WHERE d.clientId = :clientId
          AND d.statut = :terminee
          AND d.prestataireId IN :prestataireIds
          AND NOT EXISTS (
              SELECT e.id FROM EvaluationEntity e
              WHERE e.demandeId = d.id AND e.evaluateurId = :clientId AND e.note < :noteMinimale)
        GROUP BY d.prestataireId
        """)
    List<NombreParPrestataire> compterCollaborationsReussies(@Param("clientId") UUID clientId,
                                                             @Param("prestataireIds") Collection<UUID> prestataireIds,
                                                             @Param("terminee") StatutDemande terminee,
                                                             @Param("noteMinimale") short noteMinimale);

    /** Ligne de {@link #compterParStatutPourPrestataire}. */
    interface NombreParStatut {
        StatutDemande getStatut();

        long getNombre();
    }

    /** Ligne de {@link #compterRecuesParStatut}. */
    interface RecuesParStatut extends NombreParStatut {
        long getMontantDevisAcceptesXof();
    }

    /** Ligne de {@link #compterParStatutPourPrestataires}. */
    interface NombreParPrestataireEtStatut extends NombreParStatut {
        UUID getPrestataireId();
    }

    /** Ligne de {@link #compterCollaborationsReussies}. */
    interface NombreParPrestataire {
        UUID getPrestataireId();

        long getNombre();
    }
}
