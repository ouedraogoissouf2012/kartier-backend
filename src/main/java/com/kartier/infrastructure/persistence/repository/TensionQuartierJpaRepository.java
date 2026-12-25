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
 * <p>Distance : formule de haversine sur une sphère de rayon 6 371 km ({@code 12742 = 2 × 6371}), en kilomètres, comme
 * {@code GeoLocation#distanceKmTo}. {@code least(1, …)} garde l'argument de {@code asin} dans son domaine malgré les
 * erreurs d'arrondi (PostgreSQL refuse {@code asin(1.0000000000000002)}). La formule est écrite deux fois : distance de
 * la demande au quartier lu, puis à chaque autre quartier, pour vérifier qu'aucune autre zone contenant la demande n'a
 * un centre plus proche (à égalité : le plus petit identifiant, ordre des UUID de PostgreSQL).
 *
 * <p>Index : {@code idx_demandes_ouvertes_localisees_par_date} (V21) borne la lecture des demandes à la fenêtre.
 */
public interface TensionQuartierJpaRepository extends Repository<QuartierEntity, UUID> {

    @Query(value = """
        SELECT q.nom   AS nom,
               q.ville AS ville,
               (SELECT count(*)
                  FROM demandes d
                  CROSS JOIN LATERAL (
                      SELECT 12742 * asin(least(1.0, sqrt(
                                 power(sin(radians(q.latitude - d.latitude) / 2), 2)
                                 + cos(radians(d.latitude)) * cos(radians(q.latitude))
                                 * power(sin(radians(q.longitude - d.longitude) / 2), 2)))) AS km
                  ) ici
                 WHERE d.statut = 'OUVERTE'
                   AND d.created_at >= :debut
                   AND d.created_at <= :fin
                   AND d.latitude IS NOT NULL
                   AND d.longitude IS NOT NULL
                   AND ici.km <= q.rayon_km
                   AND NOT EXISTS (
                       SELECT 1
                         FROM quartiers autre
                         CROSS JOIN LATERAL (
                             SELECT 12742 * asin(least(1.0, sqrt(
                                        power(sin(radians(autre.latitude - d.latitude) / 2), 2)
                                        + cos(radians(d.latitude)) * cos(radians(autre.latitude))
                                        * power(sin(radians(autre.longitude - d.longitude) / 2), 2)))) AS km
                         ) la
                        WHERE autre.id <> q.id
                          AND la.km <= autre.rayon_km
                          AND (la.km < ici.km OR (la.km = ici.km AND autre.id < q.id)))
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
