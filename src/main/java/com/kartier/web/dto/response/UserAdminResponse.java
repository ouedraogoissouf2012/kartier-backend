package com.kartier.web.dto.response;

import com.kartier.domain.model.UserRole;
import java.time.LocalDateTime;
import java.util.UUID;

public record UserAdminResponse(
    UUID id,
    String nom,
    String email,
    String telephone,
    UserRole role,
    boolean actif,
    boolean verifie,
    LocalDateTime createdAt
) {}
