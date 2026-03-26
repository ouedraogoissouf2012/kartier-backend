package com.kartier.web.dto.response;

import com.kartier.domain.model.UserRole;

public record AuthResponse(
    String token,
    String userId,
    String nom,
    String email,
    UserRole role
) {}
