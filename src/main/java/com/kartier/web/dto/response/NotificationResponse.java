package com.kartier.web.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record NotificationResponse(
    UUID id,
    String titre,
    String message,
    boolean lue,
    LocalDateTime createdAt
) {}
