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
     * Recherche les services dont le prestataire est dans un rayon donné
     * en utilisant la formule de Haversine directement en JPQL.
     * La jointure sur users récupère les coordonnées du prestataire
     * depuis le quartier associé.
     */
    @Query(value = """
        SELECT s.*,
               u.nom           AS prestataire_nom,
               u.photo_url     AS prestataire_photo,
               q.latitude      AS lat,
               q.longitude     AS lon,
               u.verifie       AS prestataire_verifie,
               (6371 * acos(
                   cos(radians(:lat)) * cos(radians(q.latitude))
                   * cos(radians(q.longitude) - radians(:lon))
                   + sin(radians(:lat)) * sin(radians(q.latitude))
               )) AS distance_km
        FROM services_offerts s
        JOIN users u          ON u.id = s.prestataire_id
        JOIN quartiers q      ON q.id = u.quartier_id
        WHERE s.disponible = TRUE
          AND u.actif = TRUE
          AND (:categorie IS NULL OR s.categorie = :categorie)
          AND (6371 * acos(
                   cos(radians(:lat)) * cos(radians(q.latitude))
                   * cos(radians(q.longitude) - radians(:lon))
                   + sin(radians(:lat)) * sin(radians(q.latitude))
               )) <= :rayon
        ORDER BY distance_km ASC
        LIMIT 50
        """,
        nativeQuery = true)
    List<Object[]> findNearbyRaw(
        @Param("lat") double latitude,
        @Param("lon") double longitude,
        @Param("rayon") double rayonKm,
        @Param("categorie") String categorie
    );
}
