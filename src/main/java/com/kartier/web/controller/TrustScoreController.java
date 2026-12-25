package com.kartier.web.controller;

import com.kartier.application.port.in.ComputeTrustScoreUseCase;
import com.kartier.web.dto.response.TrustScoreResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/prestataires")
@RequiredArgsConstructor
@Tag(name = "Trust Score", description = "Score de confiance des prestataires")
@SecurityRequirement(name = "bearerAuth")
public class TrustScoreController {

    private final ComputeTrustScoreUseCase computeTrustScoreUseCase;

    @GetMapping("/{id}/trust-score")
    @Operation(summary = "Trust Score d'un prestataire (0 à 100), détaillé par métrique ; 404 si ce n'est pas un prestataire")
    public ResponseEntity<TrustScoreResponse> getTrustScore(@PathVariable UUID id) {
        return ResponseEntity.ok(TrustScoreResponse.from(id, computeTrustScoreUseCase.execute(id)));
    }
}
