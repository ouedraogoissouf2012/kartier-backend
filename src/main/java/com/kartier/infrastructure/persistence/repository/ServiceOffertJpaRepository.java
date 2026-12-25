package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.CategorieService;
import com.kartier.infrastructure.persistence.entity.ServiceOffertEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ServiceOffertJpaRepository extends JpaRepository<ServiceOffertEntity, UUID> {

    List<ServiceOffertEntity> findByPrestataireId(UUID prestataireId);

    /**
     * Candidats d'une recherche classée (#13) : services disponibles de prestataires actifs, au rôle PRESTATAIRE, dont
     * le quartier est à au plus {@code :rayon} km du point ({@code :lat}, {@code :lon}), de la catégorie demandée
     * ({@code NULL} : toutes) ; du plus proche au plus éloigné, puis par identifiant ; au plus {@code :limite} lignes.
     *
     * <p>Distance du grand cercle par la formule de la <b>haversine</b> (sphère de 6 371 km), stable aux petites
     * distances : 0 exactement au point même. L'ancienne loi des cosinus, {@code acos(…)}, y calculait un argument de
     * 1 + 2e-16 que PostgreSQL refuse (« input is out of range ») : toute recherche lancée depuis le centre exact d'un
     * quartier échouait. {@code LEAST(1, …)} garde l'arc sinus dans son domaine aux antipodes.
     *
     * <p>Colonnes nommées une à une (jamais {@code s.*}), dans l'ordre lu par {@code ServicePersistenceAdapter}.
     */
    @Query(value = """
        SELECT c.id, c.prestataire_id, c.categorie, c.titre, c.description, c.tarif, c.disponible, c.created_at,
               c.prestataire_nom, c.prestataire_photo, c.lat, c.lon, c.prestataire_verifie, c.distance_km
        FROM (
            SELECT s.id, s.prestataire_id, s.categorie, s.titre, s.description, s.tarif, s.disponible, s.created_at,
                   u.nom       AS prestataire_nom,
                   u.photo_url AS prestataire_photo,
                   q.latitude  AS lat,
                   q.longitude AS lon,
                   u.verifie   AS prestataire_verifie,
                   2 * 6371 * asin(LEAST(1.0, sqrt(
                       power(sin(radians(q.latitude - :lat) / 2), 2)
                       + cos(radians(:lat)) * cos(radians(q.latitude)) * power(sin(radians(q.longitude - :lon) / 2), 2)
                   ))) AS distance_km
            FROM services_offerts s
            JOIN users u     ON u.id = s.prestataire_id
            JOIN quartiers q ON q.id = u.quartier_id
            WHERE s.disponible = TRUE
              AND u.actif = TRUE
              AND u.role = 'PRESTATAIRE'
              AND (CAST(:categorie AS VARCHAR) IS NULL OR s.categorie = CAST(:categorie AS VARCHAR))
        ) c
        WHERE c.distance_km <= :rayon
        ORDER BY c.distance_km ASC, c.id ASC
        LIMIT :limite
        """,
        nativeQuery = true)
    List<Object[]> findCandidatsRaw(
        @Param("lat") double latitude,
        @Param("lon") double longitude,
        @Param("rayon") double rayonKm,
        @Param("categorie") String categorie,
        @Param("limite") int limite
    );
}
