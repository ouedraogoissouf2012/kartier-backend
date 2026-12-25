package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.QuartierEntity;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Offre et demande d'un quartier pour le surge pricing (#14), en une requête : aucune ligne si le quartier n'existe
 * pas, sinon son nom, sa ville et les deux comptes (règles de {@code TensionQuartier}).
 *
 * <p>Rattachement : la fonction {@code quartier_de_rattachement} (V22), partagée avec la heatmap des demandes (#15,
 * {@link HeatmapJpaRepository}) pour que la carte et le surge ne divergent jamais. Distance : la fonction
 * {@code distance_km} (V22), formule de haversine sur une sphère de rayon 6 371 km, en kilomètres. Le filtre
 * {@code distance_km(…) <= q.rayon_km} n'est pas une seconde règle : c'est une condition nécessaire du rattachement (la
 * fonction ne choisit qu'une zone qui contient la demande), évaluée d'abord parce qu'elle est bon marché, pour ne
 * chercher le quartier de rattachement que des demandes proches du quartier lu.
 *
 * <p>Index : {@code idx_demandes_ouvertes_localisees_par_date} (V21) borne la lecture des demandes à la fenêtre.
 */
public interface TensionQuartierJpaRepository extends Repository<QuartierEntity, UUID> {

    @Query(value = """
        SELECT q.nom   AS nom,
               q.ville AS ville,
               (SELECT count(*)
                  FROM demandes d
                 WHERE d.statut = 'OUVERTE'
                   AND d.created_at >= :debut
                   AND d.created_at <= :fin
                   AND d.latitude IS NOT NULL
                   AND d.longitude IS NOT NULL
                   AND distance_km(d.latitude, d.longitude, q.latitude, q.longitude) <= q.rayon_km
                   AND (SELECT r.quartier_id FROM quartier_de_rattachement(d.latitude, d.longitude) r) = q.id
               ) AS demandes,
               (SELECT count(*)
                  FROM users u
                 WHERE u.quartier_id = q.id
                   AND u.role = 'PRESTATAIRE'
                   AND u.actif = TRUE
                   AND EXISTS (SELECT 1
                                 FROM services_offerts s
                                WHERE s.prestataire_id = u.id
                                  AND s.disponible = TRUE)
               ) AS prestataires
          FROM quartiers q
         WHERE q.id = :quartierId
        """, nativeQuery = true)
    Optional<Ligne> mesurer(@Param("quartierId") UUID quartierId,
                             @Param("debut") LocalDateTime debut,
                             @Param("fin") LocalDateTime fin);

    /** Ligne de {@link #mesurer}. */
    interface Ligne {
        String getNom();

        String getVille();

        Long getDemandes();

        Long getPrestataires();
    }
}
