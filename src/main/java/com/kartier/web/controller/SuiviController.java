package com.kartier.web.controller;

import com.kartier.application.port.in.GetDernierePositionUseCase;
import com.kartier.application.port.in.PublierPositionUseCase;
import com.kartier.domain.model.PositionSuivi;
import com.kartier.web.dto.request.PublierPositionRequest;
import com.kartier.web.dto.response.PositionSuiviResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Suivi GPS du prestataire en chemin (#11). L'acteur est toujours l'utilisateur du jeton ({@link Authentication}),
 * jamais une valeur du corps. Le temps réel passe par STOMP ({@code /topic/tracking.{demandeId}}, client de la demande
 * seulement) : la position publiée ici y est diffusée après enregistrement. Refus : 400 saisie, 403 accès (tiers,
 * mauvais rôle, demande inexistante), 409 demande hors intervention, 429 positions trop rapprochées.
 */
@RestController
@RequestMapping("/api/v1/tracking")
@RequiredArgsConstructor
@Tag(name = "Suivi", description = "Position du prestataire en chemin, pour le client de la demande")
@SecurityRequirement(name = "bearerAuth")
public class SuiviController {

    private final PublierPositionUseCase publierPositionUseCase;
    private final GetDernierePositionUseCase getDernierePositionUseCase;

    @PostMapping("/{demandeId}/position")
    @Operation(summary = "Publier sa position (prestataire d'une demande EN_COURS, au plus une toutes les 2 s) ; "
        + "diffusée au client sur /topic/tracking.{demandeId}")
    public ResponseEntity<PositionSuiviResponse> publier(
        @PathVariable UUID demandeId,
        @Valid @RequestBody PublierPositionRequest request,
        Authentication auth
    ) {
        PositionSuivi position = publierPositionUseCase.execute(new PublierPositionUseCase.Command(
            demandeId, utilisateur(auth), request.latitude(), request.longitude()));
        return ResponseEntity.status(HttpStatus.CREATED).body(PositionSuiviResponse.de(position));
    }

    @GetMapping("/{demandeId}/position")
    @Operation(summary = "Dernière position du prestataire (client de la demande) : 200, ou 204 si aucune n'est visible "
        + "(pas encore publiée, expirée après 4 h, intervention finie)")
    public ResponseEntity<PositionSuiviResponse> derniere(@PathVariable UUID demandeId, Authentication auth) {
        return getDernierePositionUseCase.execute(new GetDernierePositionUseCase.Query(demandeId, utilisateur(auth)))
            .map(position -> ResponseEntity.ok(PositionSuiviResponse.de(position)))
            .orElseGet(() -> ResponseEntity.noContent().build());
    }

    private static UUID utilisateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
