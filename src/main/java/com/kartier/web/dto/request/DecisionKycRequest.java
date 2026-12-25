package com.kartier.web.dto.request;

import com.kartier.domain.model.kyc.DossierKyc;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Corps de {@code PUT /api/v1/admin/users/{id}/kyc-status}. Ni le décideur ni le prestataire n'y figurent : le
 * décideur est l'administrateur du jeton, le prestataire vient du chemin. Le motif est obligatoire pour un refus
 * (règle du domaine) et interdit pour une validation.
 */
public record DecisionKycRequest(
    @NotNull(message = "Le statut est obligatoire : APPROVED ou REJECTED")
    DecisionKyc statut,

    @Size(max = DossierKyc.MOTIF_LONGUEUR_MAX, message = "Le motif ne doit pas dépasser {max} caractères")
    String motif
) {}
