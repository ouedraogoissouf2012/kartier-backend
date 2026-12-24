package com.kartier.web.controller;

import com.kartier.application.port.in.CreateDemandeUseCase;
import com.kartier.application.port.in.GetDemandesClientUseCase;
import com.kartier.application.port.in.GetDemandesRecuesUseCase;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.domain.model.Demande;
import com.kartier.web.dto.request.CreateDemandeRequest;
import com.kartier.web.dto.request.UpdateDemandeStatutRequest;
import com.kartier.web.dto.response.DemandeResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/demandes")
@RequiredArgsConstructor
@Tag(name = "Demandes", description = "Gestion des demandes de service")
@SecurityRequirement(name = "bearerAuth")
public class DemandeController {

    private final CreateDemandeUseCase createDemandeUseCase;
    private final GetDemandesClientUseCase getDemandesClientUseCase;
    private final GetDemandesRecuesUseCase getDemandesRecuesUseCase;
    private final UpdateDemandeStatutUseCase updateDemandeStatutUseCase;

    @PostMapping
    @Operation(summary = "Créer une demande de service (client uniquement)")
    public ResponseEntity<DemandeResponse> create(
        @Valid @RequestBody CreateDemandeRequest request,
        Authentication auth
    ) {
        UUID clientId = UUID.fromString(auth.getName());

        Demande created = createDemandeUseCase.execute(new CreateDemandeUseCase.Command(
            clientId,
            request.prestataireId(),
            request.categorie(),
            request.titre(),
            request.description(),
            request.adresse(),
            request.latitude(),
            request.longitude()
        ));

        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(created));
    }

    @GetMapping("/mes-demandes")
    @Operation(summary = "Mes demandes (client) — triées par date décroissante")
    public ResponseEntity<List<DemandeResponse>> mesDemandes(Authentication auth) {
        UUID clientId = UUID.fromString(auth.getName());
        List<DemandeResponse> list = getDemandesClientUseCase.execute(clientId)
            .stream().map(this::toResponse).toList();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/recues")
    @Operation(summary = "Demandes reçues (prestataire) — triées par date décroissante")
    public ResponseEntity<List<DemandeResponse>> demandesRecues(Authentication auth) {
        UUID prestataireId = UUID.fromString(auth.getName());
        List<DemandeResponse> list = getDemandesRecuesUseCase.execute(prestataireId)
            .stream().map(this::toResponse).toList();
        return ResponseEntity.ok(list);
    }

    @PutMapping("/{id}/statut")
    @Operation(summary = "Mettre à jour le statut d'une demande")
    public ResponseEntity<DemandeResponse> updateStatut(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateDemandeStatutRequest request,
        Authentication auth
    ) {
        UUID userId = UUID.fromString(auth.getName());
        Demande updated = updateDemandeStatutUseCase.execute(
            new UpdateDemandeStatutUseCase.Command(id, userId, request.statut())
        );
        return ResponseEntity.ok(toResponse(updated));
    }

    private DemandeResponse toResponse(Demande d) {
        return new DemandeResponse(
            d.getId(),
            d.getClientId(),
            d.getClientNom(),
            d.getPrestataireId(),
            d.getPrestataireNom(),
            d.getCategorie(),
            d.getTitre(),
            d.getDescription(),
            d.getAdresse(),
            d.getLatitude(),
            d.getLongitude(),
            d.getStatut(),
            d.getCreatedAt(),
            d.getUpdatedAt()
        );
    }
}
