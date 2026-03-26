package com.kartier.web.controller;

import com.kartier.application.port.in.*;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.PrestataireProfile;
import com.kartier.domain.model.User;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.web.dto.request.SubmitEvaluationRequest;
import com.kartier.web.dto.request.UpdateProfileRequest;
import com.kartier.web.dto.response.PrestataireProfileResponse;
import com.kartier.web.dto.response.PrestataireStatsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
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
    private final SubmitEvaluationUseCase submitEvaluationUseCase;
    private final DemandeJpaRepository demandeRepository;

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
    @Operation(summary = "Statistiques du prestataire connecté")
    public ResponseEntity<PrestataireStatsResponse> mesStats(Authentication auth) {
        UUID myId = UUID.fromString(auth.getName());
        long total     = demandeRepository.countByPrestataireId(myId);
        long acceptees = demandeRepository.countByPrestataireIdAndStatut(myId, "ACCEPTEE");
        long terminees = demandeRepository.countByPrestataireIdAndStatut(myId, "TERMINEE");
        long refusees  = demandeRepository.countByPrestataireIdAndStatut(myId, "REFUSEE");
        int taux = total > 0 ? (int) ((acceptees + terminees) * 100 / total) : 0;
        return ResponseEntity.ok(new PrestataireStatsResponse(total, acceptees, terminees, refusees, taux));
    }

    @PostMapping("/evaluations")
    @Operation(summary = "Soumettre une évaluation")
    public ResponseEntity<Void> submitEvaluation(
        @Valid @RequestBody SubmitEvaluationRequest request,
        Authentication auth
    ) {
        UUID evaluateurId = UUID.fromString(auth.getName());
        submitEvaluationUseCase.execute(new SubmitEvaluationUseCase.Command(
            evaluateurId,
            request.evalueId(),
            request.demandeId(),
            request.note(),
            request.commentaire()
        ));
        return ResponseEntity.ok().build();
    }

    private PrestataireProfileResponse toResponse(PrestataireProfile p) {
        var services = p.getServices().stream()
            .map(s -> new PrestataireProfileResponse.ServiceItem(
                s.getId(), s.getCategorie(), s.getTitre(),
                s.getDescription(), s.getTarif(), s.isDisponible()))
            .toList();

        var evaluations = p.getEvaluations().stream()
            .map(e -> new PrestataireProfileResponse.EvaluationItem(
                e.getId(), e.getEvaluateurNom(), e.getNote(),
                e.getCommentaire(), e.getCreatedAt()))
            .toList();

        return new PrestataireProfileResponse(
            p.getId(), p.getNom(), p.getEmail(), p.getTelephone(),
            p.getPhotoUrl(), p.getQuartierNom(),
            p.getNoteMoyenne(), p.getNbEvaluations(),
            services, evaluations
        );
    }
}
