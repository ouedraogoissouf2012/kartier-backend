package com.kartier.web.dto.response;

import com.kartier.domain.model.CategorieService;

import java.math.BigDecimal;
import java.util.UUID;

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
    BigDecimal tarif,
    boolean disponible,
    Double distanceKm,
    boolean prestataireVerifie
) {}
