package com.kartier.application.port.in;

import com.kartier.domain.model.Message;

import java.util.List;
import java.util.UUID;

public interface GetMessagesUseCase {

    record Query(UUID conversationId, int page, int size) {}

    List<Message> execute(Query query);
}
