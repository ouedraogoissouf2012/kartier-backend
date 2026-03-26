package com.kartier.web.controller;

import com.kartier.application.port.in.CreateServiceUseCase;
import com.kartier.application.port.in.SearchServicesUseCase;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.web.dto.request.CreateServiceRequest;
import com.kartier.web.dto.response.ServiceOffertResponse;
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
@RequestMapping("/api/v1/services")
@RequiredArgsConstructor
@Tag(name = "Services", description = "Recherche et gestion des services")
@SecurityRequirement(name = "bearerAuth")
public class ServiceController {

    private final SearchServicesUseCase searchServicesUseCase;
    private final CreateServiceUseCase createServiceUseCase;

    @GetMapping("/search")
    @Operation(summary = "Rechercher des services à proximité")
    public ResponseEntity<List<ServiceOffertResponse>> search(
        @RequestParam double lat,
        @RequestParam double lon,
        @RequestParam(defaultValue = "5.0") double rayon,
        @RequestParam(required = false) CategorieService categorie
    ) {
        List<ServiceOffert> results = searchServicesUseCase.execute(
            new SearchServicesUseCase.Query(lat, lon, rayon, categorie)
        );

        return ResponseEntity.ok(results.stream().map(this::toResponse).toList());
    }

    @PostMapping
    @Operation(summary = "Créer un service (prestataire uniquement)")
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
            s.getTarif(),
            s.isDisponible(),
            s.getDistanceKm(),
            s.isPrestataireVerifie()
        );
    }
}
