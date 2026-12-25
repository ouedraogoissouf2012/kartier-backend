package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterLitigeUseCase;
import com.kartier.application.port.in.EscaladerLitigeUseCase;
import com.kartier.application.port.in.ListerLitigesDemandeUseCase;
import com.kartier.application.port.in.OuvrirLitigeUseCase;
import com.kartier.application.port.in.RetirerLitigeUseCase;
import com.kartier.domain.model.litige.Litige;
import com.kartier.web.dto.request.OuvrirLitigeRequest;
import com.kartier.web.dto.response.LitigeResponse;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;
import java.util.UUID;

/**
 * Litiges côté participants (#9) : ouverture, escalade, retrait, lectures. L'acteur est toujours l'utilisateur du jeton
 * ({@link Authentication}), jamais une valeur du corps. Refus : 400 saisie invalide, 403 accès (tiers, mauvaise partie,
 * ressource inexistante), 409 état (demande non contestable, litige déjà en cours ou tranché, délai, modification
 * concurrente).
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Litiges", description = "Signalement, médiation et arbitrage d'un litige entre client et prestataire")
@SecurityRequirement(name = "bearerAuth")
public class LitigeController {

    private final OuvrirLitigeUseCase ouvrirLitigeUseCase;
    private final EscaladerLitigeUseCase escaladerLitigeUseCase;
    private final RetirerLitigeUseCase retirerLitigeUseCase;
    private final ConsulterLitigeUseCase consulterLitigeUseCase;
    private final ListerLitigesDemandeUseCase listerLitigesDemandeUseCase;

    @PostMapping("/disputes")
    @Operation(summary = "Ouvrir un litige sur une demande en cours ou terminée depuis moins de 7 jours (client ou prestataire)")
    public ResponseEntity<LitigeResponse> ouvrir(@Valid @RequestBody OuvrirLitigeRequest request, Authentication auth) {
        Litige ouvert = ouvrirLitigeUseCase.execute(new OuvrirLitigeUseCase.Command(
            request.demandeId(), utilisateur(auth), request.motif(), request.description()));
        return ResponseEntity
            .created(ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(ouvert.getId()).toUri())
            .body(LitigeResponse.from(ouvert));
    }

    @PutMapping("/disputes/{id}/escalate")
    @Operation(summary = "Passer au palier suivant : médiation (partie mise en cause à tout moment, auteur après 48 h), "
        + "puis arbitrage (après 72 h de médiation)")
    public ResponseEntity<LitigeResponse> escalader(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(LitigeResponse.from(
            escaladerLitigeUseCase.execute(new EscaladerLitigeUseCase.Command(id, utilisateur(auth)))));
    }

    @PutMapping("/disputes/{id}/withdraw")
    @Operation(summary = "Retirer son litige tant qu'il n'est qu'un signalement (auteur) ; le retrait est définitif")
    public ResponseEntity<LitigeResponse> retirer(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(LitigeResponse.from(
            retirerLitigeUseCase.execute(new RetirerLitigeUseCase.Command(id, utilisateur(auth)))));
    }

    @GetMapping("/disputes/{id}")
    @Operation(summary = "Un litige (participants de la demande et administrateurs)")
    public ResponseEntity<LitigeResponse> consulter(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(LitigeResponse.from(
            consulterLitigeUseCase.execute(new ConsulterLitigeUseCase.Query(id, utilisateur(auth)))));
    }

    @GetMapping("/demandes/{demandeId}/disputes")
    @Operation(summary = "Litiges d'une demande, retirés compris, le plus récent d'abord (participants et administrateurs)")
    public ResponseEntity<List<LitigeResponse>> listerParDemande(@PathVariable UUID demandeId, Authentication auth) {
        return ResponseEntity.ok(listerLitigesDemandeUseCase
            .execute(new ListerLitigesDemandeUseCase.Query(demandeId, utilisateur(auth)))
            .stream().map(LitigeResponse::from).toList());
    }

    private static UUID utilisateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
