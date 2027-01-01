package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterDocumentKycUseCase;
import com.kartier.application.port.in.DeciderKycUseCase;
import com.kartier.application.port.in.ListerDossiersKycUseCase;
import com.kartier.domain.model.kyc.DocumentKyc;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.web.dto.request.DecisionKycRequest;
import com.kartier.web.dto.request.FiltreDossiersKyc;
import com.kartier.web.dto.response.DossierKycResponse;
import com.kartier.web.pagination.PaginationHttp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
 * Vérification d'identité côté administration (#8). Tout est réservé au rôle ADMIN (jeton), contrôlé à nouveau en
 * base par les use cases ; le prestataire concerné n'y a pas accès non plus.
 *
 * <p>La pièce est renvoyée en flux par l'API, jamais sous forme d'URL : en pièce jointe, avec son type réel, sans
 * mise en cache, et avec une politique de contenu qui empêche un navigateur d'exécuter quoi que ce soit (un PDF peut
 * contenir du script).
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Administration — KYC", description = "Examen des pièces d'identité des prestataires")
@SecurityRequirement(name = "bearerAuth")
public class AdminKycController {

    private final DeciderKycUseCase deciderKycUseCase;
    private final ConsulterDocumentKycUseCase consulterDocumentKycUseCase;
    private final ListerDossiersKycUseCase listerDossiersKycUseCase;

    @PutMapping("/users/{id}/kyc-status")
    @Operation(summary = "Valider (APPROVED) ou refuser (REJECTED, motif obligatoire) la pièce en attente d'un prestataire")
    public ResponseEntity<DossierKycResponse> decider(@PathVariable UUID id,
                                                      @Valid @RequestBody DecisionKycRequest request,
                                                      Authentication auth) {
        return ResponseEntity.ok(DossierKycResponse.from(deciderKycUseCase.execute(new DeciderKycUseCase.Command(
            administrateur(auth), id, request.statut().versStatut(), request.motif()))));
    }

    @GetMapping("/users/{id}/kyc-document")
    @Operation(summary = "Lire la pièce d'identité d'un prestataire (flux binaire, lecture journalisée)")
    public ResponseEntity<byte[]> document(@PathVariable UUID id, Authentication auth) {
        DocumentKyc document = consulterDocumentKycUseCase.execute(new ConsulterDocumentKycUseCase.Query(administrateur(auth), id));
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(document.type().typeMime()))
            .contentLength(document.taille())
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename("kyc-" + id + "." + document.type().extension())
                .build()
                .toString())
            .cacheControl(CacheControl.noStore())
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "default-src 'none'; sandbox")
            .body(document.contenu());
    }

    @GetMapping("/kyc")
    @Operation(summary = "File d'examen : dossiers d'un statut (PENDING par défaut), le plus ancien soumis d'abord, par pages "
        + "(#32)", description = "Sans paramètre de pagination : les 50 premiers dossiers de la file. Page suivante : en-tête "
        + "X-Curseur-Suivant.")
    public ResponseEntity<List<DossierKycResponse>> lister(
        @RequestParam(name = "statut", defaultValue = "PENDING") FiltreDossiersKyc statut,
        @Parameter(description = PaginationHttp.DESCRIPTION_TAILLE)
        @RequestParam(name = PaginationHttp.TAILLE, required = false) Integer taille,
        @Parameter(description = PaginationHttp.DESCRIPTION_CURSEUR)
        @RequestParam(name = PaginationHttp.CURSEUR, required = false) String curseur,
        Authentication auth
    ) {
        return PaginationHttp.reponse(listerDossiersKycUseCase
            .execute(new ListerDossiersKycUseCase.Query(administrateur(auth), statut.versStatut(), Pagination.de(taille, curseur)))
            .map(DossierKycResponse::from));
    }

    private static UUID administrateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
