package com.kartier.domain.model;

/** Indicateurs globaux de la plateforme présentés aux administrateurs. */
public record StatistiquesPlateforme(
    long totalUsers,
    long totalPrestataires,
    long totalClients,
    long totalServices,
    long totalDemandes
) {
}
