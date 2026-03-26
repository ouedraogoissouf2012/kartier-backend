package com.kartier.application.service;

import com.kartier.application.port.in.GetMessagesUseCase;
import com.kartier.application.port.in.GetConversationsUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class GetMessagesService implements GetMessagesUseCase, GetConversationsUseCase {

    private final ConversationPort conversationPort;

    public GetMessagesService(ConversationPort conversationPort) {
        this.conversationPort = conversationPort;
    }

    @Override
    public List<Message> execute(Query query) {
        return conversationPort.findMessages(query.conversationId(), query.page(), query.size());
    }

    @Override
    public List<Conversation> execute(UUID userId) {
        return conversationPort.findByUserId(userId);
    }
}
