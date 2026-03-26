package com.kartier.web.dto.request;

import com.kartier.domain.model.CategorieService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateDemandeRequest(
    UUID prestataireId,

    @NotNull(message = "La catégorie est obligatoire")
    CategorieService categorie,

    @NotBlank(message = "Le titre est obligatoire")
    @Size(max = 150)
    String titre,

    @Size(max = 1000)
    String description,

    @Size(max = 255)
    String adresse,

    Double latitude,
    Double longitude
) {}
