package com.kartier.web.controller;

import com.kartier.application.port.in.GetStatutKycUseCase;
import com.kartier.application.port.in.SoumettreKycUseCase;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.web.dto.response.StatutKycResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

/**
 * Vérification d'identité côté prestataire (#8). Réservée au rôle PRESTATAIRE (jeton), contrôlé à nouveau en base
 * par les use cases. L'identité vient toujours du jeton. De la pièce envoyée, seuls les octets sont transmis : le nom
 * du fichier et le {@code Content-Type} annoncé sont ignorés, le format est déterminé par le contenu.
 *
 * <p>Refus : 400 pièce vide, format non accepté ou partie {@code document} absente ; 403 rôle ou compte ; 409 dossier
 * en cours d'examen ou déjà validé ; 413 au-delà de 5 Mo ; 415 requête non multipart.
 */
@RestController
@RequestMapping(KycController.CHEMIN)
@RequiredArgsConstructor
@PreAuthorize("hasRole('PRESTATAIRE')")
@Tag(name = "KYC", description = "Vérification d'identité des prestataires")
@SecurityRequirement(name = "bearerAuth")
public class KycController {

    /** Racine des routes du prestataire pour sa vérification d'identité. */
    public static final String CHEMIN = "/api/v1/prestataires/kyc";

    /** Soumission de la pièce, relative à {@link #CHEMIN} ; le gestionnaire d'erreurs nomme cette limite de taille (#28). */
    public static final String SOUMISSION = "/submit";

    private final SoumettreKycUseCase soumettreKycUseCase;
    private final GetStatutKycUseCase getStatutKycUseCase;

    @PostMapping(path = SOUMISSION, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Soumettre sa pièce d'identité (partie « document » : JPEG, PNG ou PDF, 5 Mo au plus) ; "
        + "possible si rien n'a été soumis ou après un refus")
    public ResponseEntity<StatutKycResponse> soumettre(@RequestPart("document") MultipartFile document,
                                                       Authentication auth) throws IOException {
        DossierKyc soumis = soumettreKycUseCase.execute(new SoumettreKycUseCase.Command(utilisateur(auth), document.getBytes()));
        return ResponseEntity.ok(StatutKycResponse.from(soumis));
    }

    @GetMapping
    @Operation(summary = "Mon statut KYC : NOT_SUBMITTED, PENDING, APPROVED ou REJECTED (avec le motif)")
    public ResponseEntity<StatutKycResponse> statut(Authentication auth) {
        return ResponseEntity.ok(StatutKycResponse.from(getStatutKycUseCase.execute(utilisateur(auth))));
    }

    private static UUID utilisateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
