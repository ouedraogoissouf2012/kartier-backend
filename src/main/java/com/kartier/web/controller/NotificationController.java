package com.kartier.web.controller;

import com.kartier.application.port.in.CountNotificationsNonLuesUseCase;
import com.kartier.application.port.in.GetNotificationsRecuesUseCase;
import com.kartier.application.port.in.MarkNotificationsLuesUseCase;
import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.web.dto.response.NotificationResponse;
import com.kartier.web.pagination.PaginationHttp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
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

    private final GetNotificationsRecuesUseCase getNotificationsRecuesUseCase;
    private final CountNotificationsNonLuesUseCase countNotificationsNonLuesUseCase;
    private final MarkNotificationsLuesUseCase markNotificationsLuesUseCase;

    @GetMapping
    @Operation(summary = "Mes notifications, la plus récente d'abord, par pages (#32)",
        description = "Sans paramètre : les 50 notifications les plus récentes. Page suivante : en-tête X-Curseur-Suivant.")
    public ResponseEntity<List<NotificationResponse>> getMes(
        @Parameter(description = PaginationHttp.DESCRIPTION_TAILLE)
        @RequestParam(name = PaginationHttp.TAILLE, required = false) Integer taille,
        @Parameter(description = PaginationHttp.DESCRIPTION_CURSEUR)
        @RequestParam(name = PaginationHttp.CURSEUR, required = false) String curseur,
        Authentication auth
    ) {
        UUID userId = UUID.fromString(auth.getName());
        return PaginationHttp.reponse(getNotificationsRecuesUseCase
            .execute(new GetNotificationsRecuesUseCase.Query(userId, Pagination.de(taille, curseur)))
            .map(this::toResponse));
    }

    @GetMapping("/count")
    @Operation(summary = "Nombre de notifications non lues")
    public ResponseEntity<Map<String, Long>> getCount(Authentication auth) {
        UUID userId = UUID.fromString(auth.getName());
        long count = countNotificationsNonLuesUseCase.execute(userId);
        return ResponseEntity.ok(Map.of("nonLues", count));
    }

    @PutMapping("/lire-toutes")
    @Operation(summary = "Marquer toutes les notifications comme lues")
    public ResponseEntity<Void> lireTout(Authentication auth) {
        UUID userId = UUID.fromString(auth.getName());
        markNotificationsLuesUseCase.execute(userId);
        return ResponseEntity.noContent().build();
    }

    private NotificationResponse toResponse(NotificationRecue n) {
        return new NotificationResponse(n.id(), n.titre(), n.message(), n.lue(), n.createdAt());
    }
}
