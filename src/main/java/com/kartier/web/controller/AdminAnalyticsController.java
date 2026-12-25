package com.kartier.web.controller;

import com.kartier.application.port.in.GetHeatmapDemandesUseCase;
import com.kartier.application.port.in.GetRetentionCohortesUseCase;
import com.kartier.domain.model.cohorte.PlageCohortes;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;
import com.kartier.web.dto.response.CohortesResponse;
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
 * Statistiques d'administration (heatmap #15, cohortes #17) : réservées au rôle ADMIN du jeton, contrôlé à nouveau en base
 * par les use cases (#29). L'administrateur est celui du jeton.
 */
@RestController
@RequestMapping("/api/v1/admin/analytics")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Administration — analytics",
    description = "Heatmap des demandes par quartier et par catégorie ; rétention des cohortes d'inscrits")
@SecurityRequirement(name = "bearerAuth")
public class AdminAnalyticsController {

    private final GetHeatmapDemandesUseCase getHeatmapDemandesUseCase;
    private final GetRetentionCohortesUseCase getRetentionCohortesUseCase;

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

    @GetMapping("/cohorts")
    @Operation(
        summary = "Rétention des cohortes mensuelles d'inscrits à J+30, J+60, J+90, par rôle (ADMIN)",
        description = """
            Une cohorte par mois civil d'inscription de la plage (clients et prestataires, comptes désactivés compris, \
            administrateurs exclus), du plus ancien au plus récent, même sans inscrit ; pour l'ensemble, les clients et \
            les prestataires : inscrits et, à chaque jalon, part des inscrits actifs. Actif à J+N : au moins une \
            interaction dans les 30 jours qui précèdent J+N, soit [J+N−30, J+N[ après l'inscription. Interactions : \
            actions faites par l'utilisateur lui-même et datées (demande créée, message envoyé, devis proposé, devis \
            accepté ou refusé, note donnée, offre de service publiée, pièce d'identité soumise, litige ouvert, escaladé \
            ou retiré, paiement, prestation confirmée) ; les connexions ne sont pas enregistrées. Un jalon n'est mesuré \
            qu'une fois observable pour tout le mois (le 1er du mois suivant + N jours, observableLe) : avant, statut \
            EN_COURS, sans actifs ni taux (jamais 0 %). Taux en %, au dixième. Calcul servi par un cache en mémoire \
            pendant une heure, par plage (calculeLe, valableJusqua). Des comptes seulement. 400 si un mois est mal écrit, si depuis suit jusqua, si jusqua dépasse le mois en cours, si la \
            plage dépasse 24 mois ou commence avant 2000-01 ; 403 hors administrateur actif.""")
    public ResponseEntity<CohortesResponse> cohortes(
        @Parameter(description = "Premier mois d'inscription, AAAA-MM. Par défaut : les 12 mois qui finissent à jusqua",
            example = "2026-01")
        @RequestParam(value = "depuis", required = false) String depuis,
        @Parameter(description = "Dernier mois d'inscription, AAAA-MM, au plus le mois en cours. Par défaut : le mois en cours",
            example = "2026-12")
        @RequestParam(value = "jusqua", required = false) String jusqua,
        Authentication auth
    ) {
        GetRetentionCohortesUseCase.Query query = new GetRetentionCohortesUseCase.Query(UUID.fromString(auth.getName()),
            PlageCohortes.lireMois(depuis, "depuis"), PlageCohortes.lireMois(jusqua, "jusqua"));
        return ResponseEntity.ok(CohortesResponse.from(getRetentionCohortesUseCase.execute(query)));
    }
}
