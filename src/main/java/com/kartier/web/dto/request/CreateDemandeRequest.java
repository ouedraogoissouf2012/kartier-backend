package com.kartier.web.dto.request;

import com.kartier.domain.model.CategorieService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Corps de {@code POST /api/v1/demandes}. Le client est celui du jeton.
 *
 * <p>{@code latitude} et {@code longitude} (WGS 84, degrés décimaux) : facultatives, mais ensemble. Seul leur type est
 * contrôlé ici ; le point lui-même (bornes, valeurs finies, l'une sans l'autre) est jugé par le domaine
 * ({@code GeoLocation}, #33), avec le même code {@code COORDONNEES_INVALIDES} que la recherche et le suivi.
 */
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
