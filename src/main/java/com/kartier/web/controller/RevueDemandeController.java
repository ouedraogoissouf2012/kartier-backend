package com.kartier.web.controller;

import com.kartier.application.port.in.GetRevueDemandeUseCase;
import com.kartier.application.port.in.SubmitEvaluationUseCase;
import com.kartier.web.dto.request.SubmitEvaluationRequest;
import com.kartier.web.dto.response.RevueResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.UUID;

/** Revue en double aveugle d'une demande terminée (#7) : chaque participant note l'autre. */
@RestController
@RequestMapping("/api/v1/demandes/{demandeId}/review")
@RequiredArgsConstructor
@Tag(name = "Revue", description = "Évaluation en double aveugle d'une demande terminée")
@SecurityRequirement(name = "bearerAuth")
public class RevueDemandeController {

    private final SubmitEvaluationUseCase submitEvaluationUseCase;
    private final GetRevueDemandeUseCase getRevueDemandeUseCase;

    @PostMapping
    @Operation(summary = "Noter l'autre participant d'une demande terminée (une fois, dans les 72 h suivant la clôture). "
        + "Sa note n'est révélée qu'à la seconde note ou à l'échéance.")
    public ResponseEntity<RevueResponse> noter(
        @PathVariable UUID demandeId,
        @Valid @RequestBody SubmitEvaluationRequest request,
        Authentication auth
    ) {
        UUID evaluateurId = UUID.fromString(auth.getName());
        var vue = submitEvaluationUseCase.execute(
            new SubmitEvaluationUseCase.Command(demandeId, evaluateurId, request.note(), request.commentaire()));
        return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentRequestUri().build().toUri())
            .body(RevueResponse.from(vue));
    }

    @GetMapping
    @Operation(summary = "Ma note et, une fois révélée, celle de l'autre participant")
    public ResponseEntity<RevueResponse> consulter(@PathVariable UUID demandeId, Authentication auth) {
        UUID lecteurId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(RevueResponse.from(
            getRevueDemandeUseCase.execute(new GetRevueDemandeUseCase.Query(demandeId, lecteurId))));
    }
}
