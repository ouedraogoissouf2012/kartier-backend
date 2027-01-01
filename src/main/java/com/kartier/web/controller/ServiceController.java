package com.kartier.web.controller;

import com.kartier.application.port.in.ComputeMatchingScoreUseCase;
import com.kartier.application.port.in.CreateServiceUseCase;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.matching.RayonRecherche;
import com.kartier.domain.model.matching.ServiceClasse;
import com.kartier.web.dto.request.CreateServiceRequest;
import com.kartier.web.dto.response.ServiceOffertResponse;
import com.kartier.web.dto.response.ServiceTrouveResponse;
import com.kartier.web.dto.response.TarifHttp;
import io.swagger.v3.oas.annotations.Operation;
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
 * Recherche (tout compte authentifié) et publication des services. La publication est réservée au rôle PRESTATAIRE du
 * jeton, contrôlé à nouveau en base par le use case (#24, ADR 0007).
 */
@RestController
@RequestMapping("/api/v1/services")
@RequiredArgsConstructor
@Tag(name = "Services", description = "Recherche et gestion des services")
@SecurityRequirement(name = "bearerAuth")
public class ServiceController {

    private final ComputeMatchingScoreUseCase computeMatchingScoreUseCase;
    private final CreateServiceUseCase createServiceUseCase;

    @GetMapping("/search")
    @Operation(summary = "Rechercher des services à proximité, du plus pertinent au moins pertinent (score de matching, #13)",
        description = "Au plus 50 services disponibles dans le rayon (5 km par défaut), triés par score de matching décroissant "
            + "(35 × distance + 25 × Trust Score + 20 × disponibilité + 20 × historique avec l'utilisateur), puis par "
            + "distance, puis par identifiant. 400 COORDONNEES_INVALIDES si lat n'est pas dans [-90, 90] ou lon dans "
            + "[-180, 180] ; 400 RAYON_RECHERCHE_INVALIDE si le rayon n'est pas dans ]0, 50] km (#33).")
    public ResponseEntity<List<ServiceTrouveResponse>> search(
        @RequestParam double lat,
        @RequestParam double lon,
        @RequestParam(defaultValue = "" + RayonRecherche.PAR_DEFAUT_KM) double rayon,
        @RequestParam(required = false) CategorieService categorie,
        Authentication auth
    ) {
        UUID clientId = UUID.fromString(auth.getName());

        List<ServiceClasse> resultats = computeMatchingScoreUseCase.execute(
            new ComputeMatchingScoreUseCase.Query(clientId, lat, lon, rayon, categorie)
        );

        return ResponseEntity.ok(resultats.stream().map(ServiceTrouveResponse::from).toList());
    }

    @PostMapping
    @PreAuthorize("hasRole('PRESTATAIRE')")
    @Operation(summary = "Publier un service (PRESTATAIRE)",
        description = "Le prestataire est celui du jeton. 403 si le jeton n'a pas le rôle PRESTATAIRE, ou si le compte n'est "
            + "pas un prestataire actif en base (#24). tarif : francs CFA entiers, de 1 à 10 000 000, ou absent (prix à "
            + "discuter) ; sinon 400 VALIDATION_ECHOUEE (#33).")
    public ResponseEntity<ServiceOffertResponse> create(
        @Valid @RequestBody CreateServiceRequest request,
        Authentication auth
    ) {
        UUID prestataireId = UUID.fromString(auth.getName());

        ServiceOffert created = createServiceUseCase.execute(
            new CreateServiceUseCase.Command(
                prestataireId,
                request.categorie(),
                request.titre(),
                request.description(),
                request.tarif()
            )
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(created));
    }

    private ServiceOffertResponse toResponse(ServiceOffert s) {
        return new ServiceOffertResponse(
            s.getId(),
            s.getPrestataireId(),
            s.getPrestataireNom(),
            s.getPrestatairePhotoUrl(),
            s.getPrestataireLatitude(),
            s.getPrestataireLongitude(),
            s.getCategorie(),
            s.getTitre(),
            s.getDescription(),
            TarifHttp.francsCfa(s.getTarif()),
            s.isDisponible(),
            s.getDistanceKm(),
            s.isPrestataireVerifie()
        );
    }
}
