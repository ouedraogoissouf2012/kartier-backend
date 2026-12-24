package com.kartier.application.port.in;

import com.kartier.domain.model.Message;

import java.util.List;
import java.util.UUID;

public interface GetMessagesUseCase {

    /** {@code lecteurId} : l'utilisateur authentifié, qui doit participer à la conversation (#22). */
    record Query(UUID conversationId, UUID lecteurId, int page, int size) {}

    List<Message> execute(Query query);
}
