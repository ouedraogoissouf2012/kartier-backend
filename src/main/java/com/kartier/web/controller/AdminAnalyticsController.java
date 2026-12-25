package com.kartier.web.controller;

import com.kartier.application.port.in.GetHeatmapDemandesUseCase;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;
import com.kartier.web.dto.response.HeatmapResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Statistiques d'administration (#15) : réservées au rôle ADMIN du jeton, contrôlé à nouveau en base par le use case
 * (#29). L'administrateur est celui du jeton.
 */
@RestController
@RequestMapping("/api/v1/admin/analytics")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Administration — analytics", description = "Heatmap des demandes par quartier et par catégorie")
@SecurityRequirement(name = "bearerAuth")
public class AdminAnalyticsController {

    private final GetHeatmapDemandesUseCase getHeatmapDemandesUseCase;

    @GetMapping("/heatmap")
    @Operation(
        summary = "Heatmap des demandes par quartier : nombre, catégorie dominante, taux de satisfaction (ADMIN)",
        description = """
            Fenêtre glissante de 7, 30 ou 90 jours finissant à l'instant du calcul. Par quartier du référentiel : \
            demandes de tous statuts créées dans la fenêtre, rattachées par la règle du surge pricing (zone la plus \
            proche contenant la demande), réparties par catégorie ; catégorie dominante (à égalité : ordre \
            alphabétique) ; part des notes de 4 ou 5 étoiles parmi les notes révélées des clients dans la fenêtre, \
            calculée à partir de 5 notes. Calcul servi par un cache en mémoire pendant une heure (calculeLe, \
            valableJusqua). Agrégats seulement. 400 si periode est absente ou hors de 7j, 30j, 90j ; 403 hors \
            administrateur actif.""")
    public ResponseEntity<HeatmapResponse> heatmap(
        @Parameter(description = "Période : 7j, 30j ou 90j", required = true)
        @RequestParam("periode") String periode,
        Authentication auth
    ) {
        GetHeatmapDemandesUseCase.Query query = new GetHeatmapDemandesUseCase.Query(
            UUID.fromString(auth.getName()), PeriodeHeatmap.depuisCode(periode));
        return ResponseEntity.ok(HeatmapResponse.from(getHeatmapDemandesUseCase.execute(query)));
    }
}
