package com.kartier.application.service;

import com.kartier.application.port.in.CheckConversationAccessUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.exception.AccesConversationRefuseException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CheckConversationAccessService implements CheckConversationAccessUseCase {

    private final ConversationPort conversationPort;

    public CheckConversationAccessService(ConversationPort conversationPort) {
        this.conversationPort = conversationPort;
    }

    @Override
    public void execute(Query query) {
        conversationPort.findById(query.conversationId())
            .filter(conversation -> conversation.participe(query.userId()))
            .orElseThrow(AccesConversationRefuseException::new);
    }
}
