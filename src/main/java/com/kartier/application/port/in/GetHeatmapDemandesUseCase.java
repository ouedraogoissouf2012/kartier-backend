package com.kartier.application.port.in;

import com.kartier.domain.exception.AccesAnalyticsRefuseException;
import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;

import java.util.Objects;
import java.util.UUID;

/**
 * Heatmap des demandes par quartier et par catégorie (#15), réservée aux administrateurs actifs. Le calcul d'une
 * période est servi depuis un cache en mémoire pendant sa durée de vie (une heure par défaut) ; la heatmap renvoyée
 * dit quand elle a été calculée et jusqu'à quand elle est servie.
 */
public interface GetHeatmapDemandesUseCase {

    /**
     * @param adminId l'administrateur authentifié (celui du jeton, vérifié à nouveau en base)
     * @param periode la période demandée
     */
    record Query(UUID adminId, PeriodeHeatmap periode) {
        public Query {
            Objects.requireNonNull(adminId, "adminId");
            Objects.requireNonNull(periode, "periode");
        }
    }

    /** @throws AccesAnalyticsRefuseException si le compte n'est pas un administrateur actif */
    Heatmap execute(Query query);
}
