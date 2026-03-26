package com.kartier.web.controller;

import com.kartier.infrastructure.persistence.entity.NotificationEntity;
import com.kartier.infrastructure.persistence.repository.NotificationJpaRepository;
import com.kartier.web.dto.response.NotificationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@Tag(name = "Notifications", description = "Notifications in-app")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {

    private final NotificationJpaRepository repository;

    @GetMapping
    @Operation(summary = "Mes notifications")
    public ResponseEntity<List<NotificationResponse>> getMes(Authentication auth) {
        UUID userId = UUID.fromString(auth.getName());
        List<NotificationResponse> list = repository
            .findByUserIdOrderByCreatedAtDesc(userId)
            .stream()
            .map(this::toResponse)
            .toList();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/count")
    @Operation(summary = "Nombre de notifications non lues")
    public ResponseEntity<Map<String, Long>> getCount(Authentication auth) {
        UUID userId = UUID.fromString(auth.getName());
        long count = repository.countByUserIdAndLueFalse(userId);
        return ResponseEntity.ok(Map.of("nonLues", count));
    }

    @PutMapping("/lire-toutes")
    @Transactional
    @Operation(summary = "Marquer toutes les notifications comme lues")
    public ResponseEntity<Void> lireTout(Authentication auth) {
        UUID userId = UUID.fromString(auth.getName());
        repository.marquerToutesLues(userId);
        return ResponseEntity.noContent().build();
    }

    private NotificationResponse toResponse(NotificationEntity n) {
        return new NotificationResponse(n.getId(), n.getTitre(), n.getMessage(), n.isLue(), n.getCreatedAt());
    }
}
