package com.kartier.web.dto.response;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.StatutDemande;

import java.time.LocalDateTime;
import java.util.UUID;

public record DemandeResponse(
    UUID id,
    UUID clientId,
    String clientNom,
    UUID prestataireId,
    String prestataireNom,
    CategorieService categorie,
    String titre,
    String description,
    String adresse,
    Double latitude,
    Double longitude,
    StatutDemande statut,
    LocalDateTime createdAt,
    LocalDateTime updatedAt
) {}
