package com.kartier.application.service;

import com.kartier.application.port.in.GetMessagesUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.model.Message;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class GetMessagesService implements GetMessagesUseCase {

    private final ConversationPort conversationPort;

    public GetMessagesService(ConversationPort conversationPort) {
        this.conversationPort = conversationPort;
    }

    @Override
    public List<Message> execute(Query query) {
        // Seul un participant lit ; conversation inexistante et conversation d'autrui sont indiscernables (#22).
        conversationPort.findById(query.conversationId())
            .filter(conversation -> conversation.participe(query.lecteurId()))
            .orElseThrow(AccesConversationRefuseException::new);

        return conversationPort.findMessages(query.conversationId(), query.page(), query.size());
    }
}
