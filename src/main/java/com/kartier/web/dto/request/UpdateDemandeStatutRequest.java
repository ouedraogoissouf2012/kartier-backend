package com.kartier.web.dto.request;

import com.kartier.domain.model.StatutDemande;
import jakarta.validation.constraints.NotNull;

public record UpdateDemandeStatutRequest(
    @NotNull(message = "Le statut est obligatoire")
    StatutDemande statut
) {}
