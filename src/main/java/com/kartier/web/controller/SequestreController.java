package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterSequestreUseCase;
import com.kartier.application.port.in.LibererSequestreUseCase;
import com.kartier.web.dto.response.SequestreResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Séquestre des fonds d'une demande (#5). L'acteur est toujours l'utilisateur du jeton ({@link Authentication}), jamais
 * une valeur du corps. Refus : 403 accès (tiers, demande inexistante, prestataire qui voudrait libérer), 404 aucun
 * séquestre (aucun devis accepté), 409 état (aucun paiement reçu, fonds déjà réglés, prestation non terminée, litige
 * en cours ou tranché, modification concurrente).
 *
 * <p>Aucun endpoint n'encaisse ni ne rembourse : l'encaissement vient du prestataire de paiement (#4), les
 * remboursements et la libération automatique de la tâche planifiée.
 */
@RestController
@RequestMapping("/api/v1/demandes/{demandeId}/sequestre")
@RequiredArgsConstructor
@Tag(name = "Séquestre", description = "Fonds d'une demande détenus par Kartier jusqu'à la fin de la prestation")
@SecurityRequirement(name = "bearerAuth")
public class SequestreController {

    private final ConsulterSequestreUseCase consulterSequestreUseCase;
    private final LibererSequestreUseCase libererSequestreUseCase;

    @GetMapping
    @Operation(summary = "Séquestre de la demande (client ou prestataire) : statut des fonds, litiges, libération prévue")
    public ResponseEntity<SequestreResponse> consulter(@PathVariable UUID demandeId, Authentication auth) {
        return ResponseEntity.ok(SequestreResponse.from(consulterSequestreUseCase
            .execute(new ConsulterSequestreUseCase.Query(demandeId, utilisateur(auth)))));
    }

    @PutMapping("/liberer")
    @Operation(summary = "Confirmer la prestation terminée et libérer les fonds au prestataire (client de la demande), "
        + "sans attendre la fin du délai de signalement")
    public ResponseEntity<SequestreResponse> liberer(@PathVariable UUID demandeId, Authentication auth) {
        return ResponseEntity.ok(SequestreResponse.from(libererSequestreUseCase
            .execute(new LibererSequestreUseCase.Command(demandeId, utilisateur(auth)))));
    }

    private static UUID utilisateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
