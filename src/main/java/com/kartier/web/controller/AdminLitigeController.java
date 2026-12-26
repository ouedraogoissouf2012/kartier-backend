package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterSituationLitigieuseUseCase;
import com.kartier.application.port.in.ListerLitigesAdminUseCase;
import com.kartier.application.port.in.ResoudreLitigeUseCase;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.web.dto.request.ResoudreLitigeRequest;
import com.kartier.web.dto.response.LitigeResponse;
import com.kartier.web.dto.response.SituationLitigieuseResponse;
import com.kartier.web.pagination.PaginationHttp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Litiges côté administration (#9) : décision, file d'examen, situation des fonds d'une demande. Tout est réservé au
 * rôle ADMIN du jeton, contrôlé à nouveau en base par les use cases (#29). L'administrateur est celui du jeton.
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Administration — litiges", description = "Médiation, arbitrage et décision des litiges")
@SecurityRequirement(name = "bearerAuth")
public class AdminLitigeController {

    /** Les litiges qui attendent un administrateur : file par défaut. */
    private static final Set<StatutLitige> A_TRAITER = EnumSet.of(StatutLitige.MEDIATION, StatutLitige.ARBITRATION);

    private final ResoudreLitigeUseCase resoudreLitigeUseCase;
    private final ListerLitigesAdminUseCase listerLitigesAdminUseCase;
    private final ConsulterSituationLitigieuseUseCase consulterSituationLitigieuseUseCase;

    @PutMapping("/disputes/{id}/resolve")
    @Operation(summary = "Trancher un litige en médiation ou en arbitrage : décision motivée en faveur du client, du "
        + "prestataire, ou partagée (part du prestataire de 1 à 99 %)")
    public ResponseEntity<LitigeResponse> resoudre(@PathVariable UUID id, @Valid @RequestBody ResoudreLitigeRequest request,
                                                   Authentication auth) {
        return ResponseEntity.ok(LitigeResponse.from(resoudreLitigeUseCase.execute(new ResoudreLitigeUseCase.Command(
            id, administrateur(auth), request.enFaveurDe(), request.partPrestatairePourcent(), request.motivation()))));
    }

    @GetMapping("/disputes")
    @Operation(summary = "File d'examen : litiges aux statuts demandés (MEDIATION et ARBITRATION par défaut), le plus "
        + "ancien ouvert d'abord, par pages (#32)", description = "Sans paramètre de pagination : les 50 premiers litiges de la "
        + "file. Page suivante : en-tête X-Curseur-Suivant.")
    public ResponseEntity<List<LitigeResponse>> lister(
        @RequestParam(name = "statut", required = false) List<StatutLitige> statuts,
        @Parameter(description = PaginationHttp.DESCRIPTION_TAILLE)
        @RequestParam(name = PaginationHttp.TAILLE, required = false) Integer taille,
        @Parameter(description = PaginationHttp.DESCRIPTION_CURSEUR)
        @RequestParam(name = PaginationHttp.CURSEUR, required = false) String curseur,
        Authentication auth
    ) {
        Set<StatutLitige> demandes = statuts == null ? Set.of() : Set.copyOf(statuts.stream().filter(Objects::nonNull).toList());
        return PaginationHttp.reponse(listerLitigesAdminUseCase
            .execute(new ListerLitigesAdminUseCase.Query(administrateur(auth), demandes.isEmpty() ? A_TRAITER : demandes,
                Pagination.de(taille, curseur)))
            .map(LitigeResponse::from));
    }

    @GetMapping("/demandes/{demandeId}/dispute-status")
    @Operation(summary = "Situation des fonds d'une demande au regard de ses litiges : LIBRE, BLOQUE ou DECISION_A_APPLIQUER")
    public ResponseEntity<SituationLitigieuseResponse> situation(@PathVariable UUID demandeId, Authentication auth) {
        return ResponseEntity.ok(SituationLitigieuseResponse.from(consulterSituationLitigieuseUseCase
            .execute(new ConsulterSituationLitigieuseUseCase.Query(administrateur(auth), demandeId))));
    }

    private static UUID administrateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
