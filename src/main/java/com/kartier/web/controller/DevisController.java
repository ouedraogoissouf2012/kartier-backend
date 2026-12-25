package com.kartier.web.controller;

import com.kartier.application.port.in.AccepterDevisUseCase;
import com.kartier.application.port.in.GetDevisDemandeUseCase;
import com.kartier.application.port.in.ProposerDevisUseCase;
import com.kartier.application.port.in.RefuserDevisUseCase;
import com.kartier.domain.model.Devis;
import com.kartier.web.dto.request.ProposerDevisRequest;
import com.kartier.web.dto.response.DevisResponse;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Devis d'une demande (#49). L'acteur est toujours l'utilisateur du jeton ({@link Authentication}), jamais une
 * valeur du corps. Refus : 400 saisie invalide, 403 accès (tiers, mauvais rôle, ressource inexistante), 409 état
 * (devis qui n'est plus en attente, expiré, déjà accepté, demande close, modification concurrente).
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Devis", description = "Le prestataire chiffre une demande, le client accepte ou refuse")
@SecurityRequirement(name = "bearerAuth")
public class DevisController {

    private final ProposerDevisUseCase proposerDevisUseCase;
    private final GetDevisDemandeUseCase getDevisDemandeUseCase;
    private final AccepterDevisUseCase accepterDevisUseCase;
    private final RefuserDevisUseCase refuserDevisUseCase;

    @PostMapping("/demandes/{demandeId}/devis")
    @Operation(summary = "Proposer un devis (prestataire de la demande) ; remplace le devis encore en attente")
    public ResponseEntity<DevisResponse> proposer(
        @PathVariable UUID demandeId,
        @Valid @RequestBody ProposerDevisRequest request,
        Authentication auth
    ) {
        Devis propose = proposerDevisUseCase.execute(new ProposerDevisUseCase.Command(
            demandeId,
            utilisateur(auth),
            // Validé par ProposerDevisRequest : entier, entre les bornes du domaine.
            request.montantXof().longValueExact(),
            request.description()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(propose));
    }

    @GetMapping("/demandes/{demandeId}/devis")
    @Operation(summary = "Historique des devis d'une demande, le plus récent d'abord (participants uniquement)")
    public ResponseEntity<List<DevisResponse>> lister(@PathVariable UUID demandeId, Authentication auth) {
        List<DevisResponse> devis = getDevisDemandeUseCase
            .execute(new GetDevisDemandeUseCase.Query(demandeId, utilisateur(auth)))
            .stream().map(DevisController::toResponse).toList();
        return ResponseEntity.ok(devis);
    }

    @PutMapping("/devis/{devisId}/accepter")
    @Operation(summary = "Accepter un devis en attente et non expiré (client de la demande) : le montant est figé")
    public ResponseEntity<DevisResponse> accepter(@PathVariable UUID devisId, Authentication auth) {
        Devis accepte = accepterDevisUseCase.execute(new AccepterDevisUseCase.Command(devisId, utilisateur(auth)));
        return ResponseEntity.ok(toResponse(accepte));
    }

    @PutMapping("/devis/{devisId}/refuser")
    @Operation(summary = "Refuser un devis en attente (client de la demande)")
    public ResponseEntity<DevisResponse> refuser(@PathVariable UUID devisId, Authentication auth) {
        Devis refuse = refuserDevisUseCase.execute(new RefuserDevisUseCase.Command(devisId, utilisateur(auth)));
        return ResponseEntity.ok(toResponse(refuse));
    }

    private static UUID utilisateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }

    private static DevisResponse toResponse(Devis d) {
        return new DevisResponse(
            d.getId(),
            d.getDemandeId(),
            d.getPrestataireId(),
            d.getMontantXof(),
            d.getDescription(),
            d.getStatut(),
            d.getProposeLe(),
            d.getExpireLe(),
            d.getClotureLe()
        );
    }
}
