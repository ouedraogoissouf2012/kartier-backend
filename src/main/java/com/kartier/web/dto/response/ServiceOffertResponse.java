package com.kartier.web.dto.response;

import com.kartier.domain.model.CategorieService;

import java.util.UUID;

/** @param tarif francs CFA entiers (#33) ; {@code null} : prix à discuter */
public record ServiceOffertResponse(
    UUID id,
    UUID prestataireId,
    String prestataireNom,
    String prestatairePhotoUrl,
    Double prestataireLatitude,
    Double prestataireLongitude,
    CategorieService categorie,
    String titre,
    String description,
    Long tarif,
    boolean disponible,
    Double distanceKm,
    boolean prestataireVerifie
) {}
