package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.PositionSuiviEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.UUID;

public interface PositionSuiviJpaRepository extends JpaRepository<PositionSuiviEntity, UUID> {

    /**
     * Insère la position de la demande, ou remplace celle qui existe, en une instruction atomique : deux écritures
     * simultanées pour une même demande ne peuvent ni lever d'erreur d'unicité ni laisser deux lignes ; la seconde
     * attend la première puis la remplace.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
        INSERT INTO positions_suivi (demande_id, latitude, longitude, recue_le)
        VALUES (:demandeId, :latitude, :longitude, :recueLe)
        ON CONFLICT (demande_id) DO UPDATE
        SET latitude = EXCLUDED.latitude, longitude = EXCLUDED.longitude, recue_le = EXCLUDED.recue_le
        """, nativeQuery = true)
    int enregistrer(@Param("demandeId") UUID demandeId,
                    @Param("latitude") double latitude,
                    @Param("longitude") double longitude,
                    @Param("recueLe") LocalDateTime recueLe);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM PositionSuiviEntity p WHERE p.demandeId = :demandeId")
    int effacer(@Param("demandeId") UUID demandeId);

    /** @return le nombre de positions effacées */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM PositionSuiviEntity p WHERE p.recueLe <= :limite")
    int effacerRecuesJusquA(@Param("limite") LocalDateTime limite);
}
