package com.kartier.application.service;

import com.kartier.application.port.in.GetConversationsUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GetConversationsService implements GetConversationsUseCase {

    private final ConversationPort conversationPort;

    public GetConversationsService(ConversationPort conversationPort) {
        this.conversationPort = conversationPort;
    }

    @Override
    public Tranche<Conversation> execute(Query query) {
        return conversationPort.findByUserId(query.userId(), query.pagination());
    }
}
