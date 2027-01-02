package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterCertificationUseCase;
import com.kartier.application.port.in.DeciderCertificationUseCase;
import com.kartier.application.port.in.ListerCertificationsUseCase;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.web.dto.request.DecisionCertificationRequest;
import com.kartier.web.dto.request.FiltreCertifications;
import com.kartier.web.dto.response.CertificationResponse;
import com.kartier.web.dto.response.DossierCertificationResponse;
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

import java.util.List;
import java.util.UUID;

/**
 * Badge « Artisan Certifié Kartier » côté administration (#38). Tout est réservé au rôle ADMIN (jeton), contrôlé à
 * nouveau en base par les use cases ; le prestataire concerné n'y a pas accès non plus.
 *
 * <p>Une seule route de décision, parce que la prise en revue et la décision partagent les mêmes contrôles d'état :
 * le corps porte l'action (EN_REVUE, CERTIFIEE, REFUSEE), et le domaine arbitre ce qui est possible.
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Administration — Certification", description = "Examen des demandes de badge des prestataires")
@SecurityRequirement(name = "bearerAuth")
public class AdminCertificationController {

    private final ListerCertificationsUseCase listerCertificationsUseCase;
    private final ConsulterCertificationUseCase consulterCertificationUseCase;
    private final DeciderCertificationUseCase deciderCertificationUseCase;

    @GetMapping("/certifications")
    @Operation(summary = "File d'examen : dossiers d'un statut (DEMANDEE par défaut), la demande la plus ancienne "
        + "d'abord, par pages (#32)",
        description = "Sans paramètre de pagination : les 50 premiers dossiers de la file. Page suivante : en-tête "
            + "X-Curseur-Suivant.")
    public ResponseEntity<List<CertificationResponse>> lister(
        @RequestParam(name = "statut", defaultValue = "DEMANDEE") FiltreCertifications statut,
        @Parameter(description = PaginationHttp.DESCRIPTION_TAILLE)
        @RequestParam(name = PaginationHttp.TAILLE, required = false) Integer taille,
        @Parameter(description = PaginationHttp.DESCRIPTION_CURSEUR)
        @RequestParam(name = PaginationHttp.CURSEUR, required = false) String curseur,
        Authentication auth
    ) {
        return PaginationHttp.reponse(listerCertificationsUseCase
            .execute(new ListerCertificationsUseCase.Query(administrateur(auth), statut.versStatut(),
                Pagination.de(taille, curseur)))
            .map(CertificationResponse::from));
    }

    @GetMapping("/users/{id}/certification")
    @Operation(summary = "Dossier de badge d'un prestataire, avec l'historique complet des actions (404 s'il n'en a "
        + "jamais demandé)")
    public ResponseEntity<DossierCertificationResponse> consulter(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(DossierCertificationResponse.from(consulterCertificationUseCase
            .execute(new ConsulterCertificationUseCase.Query(administrateur(auth), id))));
    }

    @PutMapping("/users/{id}/certification")
    @Operation(summary = "Prendre en revue (EN_REVUE), attribuer le badge (CERTIFIEE) ou refuser la demande (REFUSEE, "
        + "motif obligatoire)",
        description = "L'attribution du badge marque aussi le compte « vérifié », source de la métrique VERIFICATION du "
            + "Trust Score (#6). Un refus notifie le prestataire avec son motif.")
    public ResponseEntity<CertificationResponse> decider(@PathVariable UUID id,
                                                         @Valid @RequestBody DecisionCertificationRequest request,
                                                         Authentication auth) {
        return ResponseEntity.ok(CertificationResponse.from(deciderCertificationUseCase.execute(
            new DeciderCertificationUseCase.Command(administrateur(auth), id, request.statut().versStatut(),
                request.motif()))));
    }

    private static UUID administrateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
