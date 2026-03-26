package com.kartier.web.controller;

import com.kartier.application.port.in.GetAllUsersUseCase;
import com.kartier.application.port.in.ToggleUserActifUseCase;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.ServiceOffertJpaRepository;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import com.kartier.web.dto.response.UserAdminResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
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
    private final UserJpaRepository userJpaRepository;
    private final ServiceOffertJpaRepository serviceOffertJpaRepository;
    private final DemandeJpaRepository demandeJpaRepository;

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
        var entity = userJpaRepository.findById(id)
            .orElseThrow(() -> new RuntimeException("Utilisateur non trouvé"));
        entity.setVerifie(!entity.isVerifie());
        var saved = userJpaRepository.save(entity);
        return ResponseEntity.ok(new UserAdminResponse(
            saved.getId(), saved.getNom(), saved.getEmail(), saved.getTelephone(),
            saved.getRole(), saved.isActif(), saved.isVerifie(), saved.getCreatedAt()
        ));
    }

    @GetMapping("/stats")
    @Operation(summary = "Statistiques globales de la plateforme")
    public ResponseEntity<Map<String, Long>> getStats() {
        long totalUsers      = userJpaRepository.count();
        long totalPrestataires = userJpaRepository.countByRole(UserRole.PRESTATAIRE);
        long totalClients    = userJpaRepository.countByRole(UserRole.CLIENT);
        long totalServices   = serviceOffertJpaRepository.count();
        long totalDemandes   = demandeJpaRepository.count();

        return ResponseEntity.ok(Map.of(
            "totalUsers",       totalUsers,
            "totalPrestataires",totalPrestataires,
            "totalClients",     totalClients,
            "totalServices",    totalServices,
            "totalDemandes",    totalDemandes
        ));
    }

    private UserAdminResponse toResponse(User u) {
        return new UserAdminResponse(
            u.getId(), u.getNom(), u.getEmail(), u.getTelephone(),
            u.getRole(), u.isActif(), u.isVerifie(), u.getCreatedAt()
        );
    }
}
