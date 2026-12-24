package com.kartier.web.dto.response;

import com.kartier.domain.model.StatistiquesPlateforme;

/** Mêmes clés JSON que l'ancienne réponse {@code Map<String, Long>} de {@code GET /admin/stats}. */
public record StatistiquesPlateformeResponse(
    long totalUsers,
    long totalPrestataires,
    long totalClients,
    long totalServices,
    long totalDemandes
) {
    public static StatistiquesPlateformeResponse from(StatistiquesPlateforme stats) {
        return new StatistiquesPlateformeResponse(
            stats.totalUsers(),
            stats.totalPrestataires(),
            stats.totalClients(),
            stats.totalServices(),
            stats.totalDemandes()
        );
    }
}
