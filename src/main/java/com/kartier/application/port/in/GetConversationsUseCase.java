package com.kartier.application.port.in;

import com.kartier.domain.model.Conversation;

import java.util.List;
import java.util.UUID;

public interface GetConversationsUseCase {
    List<Conversation> execute(UUID userId);
}
