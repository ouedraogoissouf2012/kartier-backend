package com.kartier.web.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record MessageResponse(
    UUID id,
    UUID conversationId,
    UUID auteurId,
    String auteurNom,
    String contenu,
    boolean lu,
    LocalDateTime createdAt
) {}
