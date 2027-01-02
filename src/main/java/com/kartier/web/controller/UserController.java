package com.kartier.web.controller;

import com.kartier.application.port.in.*;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.PrestataireProfile;
import com.kartier.domain.model.User;
import com.kartier.domain.model.statistiques.PeriodeStatistiques;
import com.kartier.web.dto.request.UpdateProfileRequest;
import com.kartier.web.config.IdentifiantCorrelation;
import com.kartier.web.dto.response.CodeErreurHttp;
import com.kartier.web.dto.response.ErrorResponse;
import com.kartier.web.dto.response.PrestataireProfileResponse;
import com.kartier.web.dto.response.PrestataireStatsResponse;
import com.kartier.web.dto.response.TarifHttp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Utilisateurs", description = "Profils et évaluations")
@SecurityRequirement(name = "bearerAuth")
public class UserController {

    private final GetPrestataireProfileUseCase getProfileUseCase;
    private final UpdateProfileUseCase updateProfileUseCase;
    private final GetStatistiquesPrestataireUseCase getStatistiquesPrestataireUseCase;

    @GetMapping("/{id}/profile")
    @Operation(summary = "Voir le profil d'un prestataire")
    public ResponseEntity<PrestataireProfileResponse> getProfile(@PathVariable UUID id) {
        return ResponseEntity.ok(toResponse(getProfileUseCase.execute(id)));
    }

    @GetMapping("/me")
    @Operation(summary = "Voir mon propre profil")
    public ResponseEntity<PrestataireProfileResponse> getMyProfile(Authentication auth) {
        UUID myId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(toResponse(getProfileUseCase.execute(myId)));
    }

    @PutMapping("/me")
    @Operation(summary = "Modifier mon profil")
    public ResponseEntity<PrestataireProfileResponse> updateMyProfile(
        @Valid @RequestBody UpdateProfileRequest request,
        Authentication auth
    ) {
        UUID myId = UUID.fromString(auth.getName());
        updateProfileUseCase.execute(new UpdateProfileUseCase.Command(
            myId, request.nom(), request.telephone(), request.photoUrl(), request.quartierId()
        ));
        return ResponseEntity.ok(toResponse(getProfileUseCase.execute(myId)));
    }

    @GetMapping("/me/stats")
    @PreAuthorize("hasRole('PRESTATAIRE')")
    @Operation(
        summary = "Statistiques d'activité du prestataire connecté (PRESTATAIRE)",
        description = """
            Tous les chiffres portent sur les demandes adressées au prestataire et reçues (date de création) pendant la \
            période, chacune dans son statut au moment du calcul ; jamais les demandes d'un autre prestataire, celles \
            adressées à personne, ni celles où il est client. Période : tout l'historique (tout, par défaut) ou fenêtre \
            glissante de 7, 30 ou 90 jours qui finit à l'instant du calcul (fin), bornes incluses (debut, null pour tout). \
            totalDemandes = demandesEnAttente (OUVERTE) + demandesEnCours (EN_COURS) + demandesTerminees (TERMINEE) + \
            demandesAnnulees (ANNULEE : refusées par le prestataire ou retirées par le client avant acceptation, \
            indiscernables tant que l'auteur d'une transition n'est pas conservé, #56). demandesAcceptees = en cours + \
            terminées. tauxAcceptation = 100 × acceptées / (acceptées + annulées), entier arrondi vers le bas ; null si \
            aucune demande n'a reçu d'issue ; les annulations du client y comptent : c'est une borne basse. \
            montantDevisAcceptesXof : somme des devis acceptés de ces demandes, sauf annulées, en francs CFA ; ce n'est \
            pas un revenu (aucun paiement ne transite par Kartier sans prestataire de paiement, #4 ; un litige peut \
            rembourser le client). Une seule requête d'agrégation. 400 si periode est hors de tout, 7j, 30j, 90j ; 403 \
            pour un jeton d'un autre rôle.""")
    public ResponseEntity<PrestataireStatsResponse> mesStats(
        @Parameter(description = "Période : tout (par défaut), 7j, 30j ou 90j")
        @RequestParam(value = "periode", defaultValue = PeriodeStatistiques.CODE_PAR_DEFAUT) String periode,
        Authentication auth
    ) {
        GetStatistiquesPrestataireUseCase.Query query = new GetStatistiquesPrestataireUseCase.Query(
            UUID.fromString(auth.getName()), PeriodeStatistiques.depuisCode(periode));
        return ResponseEntity.ok(PrestataireStatsResponse.from(getStatistiquesPrestataireUseCase.execute(query)));
    }

    /**
     * Route retirée (#7, #25) : elle laissait noter n'importe qui, sans demande, en contournant le double aveugle.
     * Elle répond 410 en désignant la route de remplacement plutôt que de disparaître en silence (sans elle, la
     * requête tomberait sur une 500). Le corps n'est pas lu. À supprimer quand plus aucun client ne l'appelle.
     */
    @Deprecated
    @PostMapping("/evaluations")
    @Operation(summary = "Retirée : répond 410. Utiliser POST /api/v1/demandes/{id}/review", deprecated = true)
    public ResponseEntity<ErrorResponse> submitEvaluationRetiree(HttpServletRequest requete) {
        return ResponseEntity.status(HttpStatus.GONE).body(ErrorResponse.of(410, CodeErreurHttp.ROUTE_RETIREE.name(),
            "Route retirée : une évaluation se donne sur une demande terminée, via POST /api/v1/demandes/{id}/review",
            IdentifiantCorrelation.de(requete)));
    }

    private PrestataireProfileResponse toResponse(PrestataireProfile p) {
        var services = p.getServices().stream()
            .map(s -> new PrestataireProfileResponse.ServiceItem(
                s.getId(), s.getCategorie(), s.getTitre(),
                s.getDescription(), TarifHttp.francsCfa(s.getTarif()), s.isDisponible()))
            .toList();

        var evaluations = p.getEvaluations().stream()
            .map(e -> new PrestataireProfileResponse.EvaluationItem(
                e.getId(), e.getEvaluateurNom(), e.getNote(),
                e.getCommentaire(), e.getCreatedAt()))
            .toList();

        return new PrestataireProfileResponse(
            p.getId(), p.getNom(), p.getEmail(), p.getTelephone(),
            p.getPhotoUrl(), p.getQuartierNom(),
            p.getNoteMoyenne(), p.getNbEvaluations(), p.isCertifie(),
            services, evaluations
        );
    }
}
