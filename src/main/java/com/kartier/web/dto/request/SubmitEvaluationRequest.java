package com.kartier.web.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Note d'un participant sur une demande terminée (#7). Ni l'évaluateur ni l'évalué ne se choisissent : le premier
 * est l'utilisateur authentifié, le second l'autre participant de la demande. Un champ {@code evalueId} envoyé
 * malgré tout est ignoré.
 */
public record SubmitEvaluationRequest(
    @NotNull(message = "La note est obligatoire")
    @Min(value = 1, message = "La note doit être comprise entre 1 et 5")
    @Max(value = 5, message = "La note doit être comprise entre 1 et 5")
    Integer note,

    @Size(max = 500, message = "Le commentaire ne peut pas dépasser 500 caractères")
    String commentaire
) {}
