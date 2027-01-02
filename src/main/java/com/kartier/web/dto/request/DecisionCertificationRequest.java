package com.kartier.web.dto.request;

import com.kartier.domain.model.certification.Certification;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Corps de {@code PUT /api/v1/admin/users/{id}/certification}. Ni l'auteur ni le prestataire n'y figurent : l'auteur
 * est l'administrateur du jeton, le prestataire vient du chemin. Le motif est obligatoire pour un refus (règle du
 * domaine) et interdit ailleurs.
 */
public record DecisionCertificationRequest(
    @NotNull(message = "L'action est obligatoire : EN_REVUE, CERTIFIEE ou REFUSEE")
    ActionCertification statut,

    @Size(max = Certification.MOTIF_LONGUEUR_MAX, message = "Le motif ne doit pas dépasser {max} caractères")
    String motif
) {}
