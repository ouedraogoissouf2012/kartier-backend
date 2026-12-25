package com.kartier.web.controller;

import com.kartier.application.port.in.ComputeSurgePricingUseCase;
import com.kartier.web.dto.response.SurgePricingResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/pricing")
@RequiredArgsConstructor
@Tag(name = "Tarification", description = "Surge pricing : majoration indicative en période de forte demande")
@SecurityRequirement(name = "bearerAuth")
public class PricingController {

    private final ComputeSurgePricingUseCase computeSurgePricingUseCase;

    @GetMapping("/surge")
    @Operation(
        summary = "Majoration indicative d'un quartier (surge pricing) ; tout compte connecté",
        description = """
            Ratio = demandes OUVERTE créées dans les 24 dernières heures et rattachées au quartier (zone la plus proche \
            contenant la demande) / prestataires actifs du quartier ayant au moins un service disponible (au moins 1). \
            Ratio strictement supérieur à 3 → ×1.25, à 5 → ×1.50, à 10 → ×2.00 ; plafond ×2.50. Indicateur seulement : \
            aucun devis ni paiement n'est modifié. 400 si quartier_id est absent ou n'est pas un UUID, 404 si le \
            quartier n'existe pas.""")
    public ResponseEntity<SurgePricingResponse> surge(
        @Parameter(description = "Identifiant (UUID) du quartier", required = true)
        @RequestParam("quartier_id") UUID quartierId
    ) {
        return ResponseEntity.ok(SurgePricingResponse.from(computeSurgePricingUseCase.execute(quartierId)));
    }
}
