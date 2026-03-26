package com.kartier.web.dto.response;

public record PrestataireStatsResponse(
    long totalDemandes,
    long demandesAcceptees,
    long demandesTerminees,
    long demandesRefusees,
    int tauxAcceptation
) {}
