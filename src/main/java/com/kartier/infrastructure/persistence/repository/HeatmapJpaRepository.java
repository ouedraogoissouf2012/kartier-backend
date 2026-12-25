package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.QuartierEntity;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Activité des quartiers pour la heatmap (#15), en <b>une requête</b> : un seul instantané de la base, quel que soit le
 * nombre de quartiers, de demandes et de notes.
 *
 * <p>Rattachement : la fonction {@code quartier_de_rattachement} (V22), celle de la requête du surge pricing
 * ({@link TensionQuartierJpaRepository}). Lignes rendues :
 * <ul>
 *   <li>une par quartier et par catégorie demandée dans la fenêtre ({@code localisee} vrai) ;</li>
 *   <li>une par quartier sans demande dans la fenêtre (catégorie, compte et {@code localisee} absents) ;</li>
 *   <li>une par catégorie de demandes hors carte : quartier absent, {@code localisee} faux sans coordonnées, vrai hors
 *       de toute zone ;</li>
 *   <li>les notes révélées du quartier (de 1 à 5 étoiles), répétées sur chacune de ses lignes ; absentes sans note.</li>
 * </ul>
 * Aucun identifiant d'utilisateur ni aucune coordonnée de demande n'est lu hors de la base.
 */
public interface HeatmapJpaRepository extends Repository<QuartierEntity, UUID> {

    @Query(value = """
        WITH demandes_fenetre AS (
            SELECT d.categorie,
                   (d.latitude IS NOT NULL AND d.longitude IS NOT NULL) AS localisee,
                   (SELECT r.quartier_id
                      FROM quartier_de_rattachement(d.latitude, d.longitude) r) AS quartier_id
              FROM demandes d
             WHERE d.created_at >= :debut
               AND d.created_at <= :fin
        ),
        demandes_comptees AS (
            SELECT quartier_id, localisee, categorie, count(*) AS demandes
              FROM demandes_fenetre
             GROUP BY quartier_id, localisee, categorie
        ),
        notes_revelees AS (
            SELECT (SELECT r.quartier_id FROM quartier_de_rattachement(d.latitude, d.longitude) r) AS quartier_id,
                   count(*) FILTER (WHERE e.note = 1) AS note1,
                   count(*) FILTER (WHERE e.note = 2) AS note2,
                   count(*) FILTER (WHERE e.note = 3) AS note3,
                   count(*) FILTER (WHERE e.note = 4) AS note4,
                   count(*) FILTER (WHERE e.note = 5) AS note5
              FROM evaluations e
              JOIN demandes d ON d.id = e.demande_id
             WHERE e.revealed_at >= :debut
               AND e.revealed_at <= :fin
               AND e.evaluateur_id = d.client_id
             GROUP BY 1
        )
        SELECT q.id        AS quartierId,
               q.nom       AS nom,
               q.ville     AS ville,
               q.latitude  AS latitude,
               q.longitude AS longitude,
               q.rayon_km  AS rayonKm,
               c.localisee AS localisee,
               c.categorie AS categorie,
               c.demandes  AS demandes,
               n.note1     AS note1,
               n.note2     AS note2,
               n.note3     AS note3,
               n.note4     AS note4,
               n.note5     AS note5
          FROM quartiers q
          FULL JOIN demandes_comptees c ON c.quartier_id = q.id
          LEFT JOIN notes_revelees n ON n.quartier_id = q.id
        """, nativeQuery = true)
    List<LigneActivite> releverEntre(@Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);

    /** Ligne de {@link #releverEntre}. */
    interface LigneActivite {
        UUID getQuartierId();

        String getNom();

        String getVille();

        Double getLatitude();

        Double getLongitude();

        Double getRayonKm();

        Boolean getLocalisee();

        String getCategorie();

        Long getDemandes();

        Long getNote1();

        Long getNote2();

        Long getNote3();

        Long getNote4();

        Long getNote5();
    }
}
