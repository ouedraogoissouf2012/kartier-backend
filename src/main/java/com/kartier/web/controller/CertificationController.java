package com.kartier.web.controller;

import com.kartier.application.port.in.DemanderCertificationUseCase;
import com.kartier.application.port.in.GetCertificationUseCase;
import com.kartier.web.dto.response.CertificationResponse;
import com.kartier.web.dto.response.SituationCertificationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Badge « Artisan Certifié Kartier » côté prestataire (#38). Réservé au rôle PRESTATAIRE (jeton), contrôlé à nouveau
 * en base par les use cases. L'identité vient toujours du jeton : un prestataire ne demande le badge que pour
 * lui-même, et le chemin ne porte aucun identifiant qui permettrait d'en désigner un autre.
 *
 * <p>Refus de la demande : 403 rôle ou compte désactivé ; 409 critères non remplis (le message les énumère), examen
 * en cours, badge déjà acquis, ou délai qui suit un refus non écoulé (le message donne la date).
 */
@RestController
@RequestMapping(CertificationController.CHEMIN)
@RequiredArgsConstructor
@PreAuthorize("hasRole('PRESTATAIRE')")
@Tag(name = "Certification", description = "Badge « Artisan Certifié Kartier » des prestataires")
@SecurityRequirement(name = "bearerAuth")
public class CertificationController {

    /** Racine des routes du prestataire pour son badge. */
    public static final String CHEMIN = "/api/v1/prestataires/certification";

    private final GetCertificationUseCase getCertificationUseCase;
    private final DemanderCertificationUseCase demanderCertificationUseCase;

    @GetMapping
    @Operation(summary = "Mon badge : l'état de mon dossier et, critère par critère, ce qui est acquis et ce qui manque",
        description = "peutDemander dit si une demande est recevable maintenant : le client en fait l'état actif de son "
            + "bouton sans rejouer les règles. Chaque critère est rendu avec son libellé, qui cite son propre seuil.")
    public ResponseEntity<SituationCertificationResponse> situation(Authentication auth) {
        return ResponseEntity.ok(SituationCertificationResponse.from(getCertificationUseCase.execute(utilisateur(auth))));
    }

    @PostMapping
    @Operation(summary = "Demander le badge ; possible si tous les critères sont remplis et, après un refus, une fois le "
        + "délai écoulé")
    public ResponseEntity<CertificationResponse> demander(Authentication auth) {
        return ResponseEntity.ok(CertificationResponse.from(demanderCertificationUseCase.execute(utilisateur(auth))));
    }

    private static UUID utilisateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
