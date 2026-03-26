package com.kartier.application.port.in;

import com.kartier.domain.model.Conversation;

import java.util.UUID;

public interface GetOrCreateConversationUseCase {

    record Command(
        UUID clientId,
        UUID prestataireId,
        UUID demandeId   // nullable
    ) {}

    Conversation execute(Command command);
}
