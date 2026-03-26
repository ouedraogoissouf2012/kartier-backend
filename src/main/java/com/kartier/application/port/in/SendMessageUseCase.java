package com.kartier.application.port.in;

import com.kartier.domain.model.Message;

import java.util.UUID;

public interface SendMessageUseCase {

    record Command(
        UUID conversationId,
        UUID auteurId,
        String contenu
    ) {}

    Message execute(Command command);
}
