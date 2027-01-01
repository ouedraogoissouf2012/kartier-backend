package com.kartier.web.controller;

import com.kartier.application.port.in.CreateDemandeUseCase;
import com.kartier.application.port.in.GetDemandesClientUseCase;
import com.kartier.application.port.in.GetDemandesRecuesUseCase;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.web.dto.request.CreateDemandeRequest;
import com.kartier.web.dto.request.UpdateDemandeStatutRequest;
import com.kartier.web.dto.response.DemandeResponse;
import com.kartier.web.pagination.PaginationHttp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Demandes de service (#24, ADR 0007). La création et les deux listes sont réservées au rôle du jeton ; la création est
 * contrôlée à nouveau en base par le use case (appelant et prestataire visé). Le changement de statut n'a pas de filtre
 * de rôle : la participation à la demande décide (domaine, #21).
 */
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
    @PreAuthorize("hasRole('CLIENT')")
    @Operation(summary = "Créer une demande de service (CLIENT)",
        description = "Le client est celui du jeton ; prestataireId est facultatif. 403 si le jeton n'a pas le rôle CLIENT, "
            + "si le compte n'est pas un client actif en base, ou si prestataireId ne désigne pas un prestataire actif "
            + "(« Prestataire inaccessible », même réponse que le compte soit inexistant, d'un autre rôle ou désactivé) (#24). "
            + "latitude et longitude : ensemble ou pas du tout, dans [-90, 90] et [-180, 180] ; sinon 400 "
            + "COORDONNEES_INVALIDES, contrôlé après l'accès (#33).")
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
    @PreAuthorize("hasRole('CLIENT')")
    @Operation(summary = "Mes demandes (CLIENT) — la plus récente d'abord, par pages (#32)",
        description = "Sans paramètre : les 50 demandes les plus récentes. Page suivante : en-tête X-Curseur-Suivant.")
    public ResponseEntity<List<DemandeResponse>> mesDemandes(
        @Parameter(description = PaginationHttp.DESCRIPTION_TAILLE)
        @RequestParam(name = PaginationHttp.TAILLE, required = false) Integer taille,
        @Parameter(description = PaginationHttp.DESCRIPTION_CURSEUR)
        @RequestParam(name = PaginationHttp.CURSEUR, required = false) String curseur,
        Authentication auth
    ) {
        UUID clientId = UUID.fromString(auth.getName());
        return PaginationHttp.reponse(getDemandesClientUseCase
            .execute(new GetDemandesClientUseCase.Query(clientId, Pagination.de(taille, curseur)))
            .map(this::toResponse));
    }

    @GetMapping("/recues")
    @PreAuthorize("hasRole('PRESTATAIRE')")
    @Operation(summary = "Demandes reçues (PRESTATAIRE) — la plus récente d'abord, par pages (#32)",
        description = "Sans paramètre : les 50 demandes les plus récentes. Page suivante : en-tête X-Curseur-Suivant.")
    public ResponseEntity<List<DemandeResponse>> demandesRecues(
        @Parameter(description = PaginationHttp.DESCRIPTION_TAILLE)
        @RequestParam(name = PaginationHttp.TAILLE, required = false) Integer taille,
        @Parameter(description = PaginationHttp.DESCRIPTION_CURSEUR)
        @RequestParam(name = PaginationHttp.CURSEUR, required = false) String curseur,
        Authentication auth
    ) {
        UUID prestataireId = UUID.fromString(auth.getName());
        return PaginationHttp.reponse(getDemandesRecuesUseCase
            .execute(new GetDemandesRecuesUseCase.Query(prestataireId, Pagination.de(taille, curseur)))
            .map(this::toResponse));
    }

    @PutMapping("/{id}/statut")
    @Operation(summary = "Mettre à jour le statut d'une demande (son client ou son prestataire, selon la transition)")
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
