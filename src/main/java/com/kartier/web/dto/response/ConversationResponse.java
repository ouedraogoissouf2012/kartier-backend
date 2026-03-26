package com.kartier.web.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record ConversationResponse(
    UUID id,
    UUID clientId,
    String clientNom,
    UUID prestataireId,
    String prestataireNom,
    UUID demandeId,
    MessageResponse dernierMessage,
    LocalDateTime createdAt
) {}
