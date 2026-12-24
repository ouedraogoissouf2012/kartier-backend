package com.kartier.application.service;

import com.kartier.application.port.in.GetConversationsUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.model.Conversation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class GetConversationsService implements GetConversationsUseCase {

    private final ConversationPort conversationPort;

    public GetConversationsService(ConversationPort conversationPort) {
        this.conversationPort = conversationPort;
    }

    @Override
    public List<Conversation> execute(UUID userId) {
        return conversationPort.findByUserId(userId);
    }
}
