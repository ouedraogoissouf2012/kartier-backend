package com.kartier.web.controller;

import com.kartier.application.port.in.GetAllUsersUseCase;
import com.kartier.application.port.in.GetStatistiquesPlateformeUseCase;
import com.kartier.application.port.in.ToggleUserActifUseCase;
import com.kartier.application.port.in.ToggleUserVerifieUseCase;
import com.kartier.domain.model.User;
import com.kartier.web.dto.response.StatistiquesPlateformeResponse;
import com.kartier.web.dto.response.UserAdminResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Administration", description = "Endpoints réservés aux administrateurs")
@SecurityRequirement(name = "bearerAuth")
public class AdminController {

    private final GetAllUsersUseCase getAllUsersUseCase;
    private final ToggleUserActifUseCase toggleUserActifUseCase;
    private final ToggleUserVerifieUseCase toggleUserVerifieUseCase;
    private final GetStatistiquesPlateformeUseCase getStatistiquesPlateformeUseCase;

    @GetMapping("/users")
    @Operation(summary = "Lister tous les utilisateurs")
    public ResponseEntity<List<UserAdminResponse>> getAllUsers() {
        List<UserAdminResponse> users = getAllUsersUseCase.execute()
            .stream()
            .map(this::toResponse)
            .toList();
        return ResponseEntity.ok(users);
    }

    @PutMapping("/users/{id}/toggle-actif")
    @Operation(summary = "Activer ou désactiver un compte utilisateur")
    public ResponseEntity<UserAdminResponse> toggleActif(@PathVariable UUID id) {
        User updated = toggleUserActifUseCase.execute(id);
        return ResponseEntity.ok(toResponse(updated));
    }

    @PutMapping("/users/{id}/toggle-verifie")
    @Operation(summary = "Vérifier ou retirer la vérification d'un prestataire")
    public ResponseEntity<UserAdminResponse> toggleVerifie(@PathVariable UUID id) {
        User updated = toggleUserVerifieUseCase.execute(id);
        return ResponseEntity.ok(toResponse(updated));
    }

    @GetMapping("/stats")
    @Operation(summary = "Statistiques globales de la plateforme")
    public ResponseEntity<StatistiquesPlateformeResponse> getStats() {
        return ResponseEntity.ok(StatistiquesPlateformeResponse.from(getStatistiquesPlateformeUseCase.execute()));
    }

    private UserAdminResponse toResponse(User u) {
        return new UserAdminResponse(
            u.getId(), u.getNom(), u.getEmail(), u.getTelephone(),
            u.getRole(), u.isActif(), u.isVerifie(), u.getCreatedAt()
        );
    }
}
