package com.kartier.web.dto.request;

import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.DecisionLitige;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Corps de {@code PUT /api/v1/admin/disputes/{id}/resolve}. Le décideur n'y figure pas : c'est l'administrateur du
 * jeton. {@code partPrestatairePourcent} est obligatoire pour un partage (1 à 99) et interdit sinon (règles du
 * domaine, {@link DecisionLitige#prononcer}).
 */
public record ResoudreLitigeRequest(
    @NotNull(message = "Le bénéficiaire est obligatoire : CLIENT, PRESTATAIRE ou PARTAGE")
    BeneficiaireDecision enFaveurDe,

    Integer partPrestatairePourcent,

    @NotBlank(message = "La motivation est obligatoire")
    @Size(max = DecisionLitige.MOTIVATION_LONGUEUR_MAX, message = "La motivation ne doit pas dépasser {max} caractères")
    String motivation
) {}
