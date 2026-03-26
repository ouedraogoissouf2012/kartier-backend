package com.kartier.application.service;

import com.kartier.application.port.in.SendMessageUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.model.Message;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SendMessageService implements SendMessageUseCase {

    private final ConversationPort conversationPort;

    public SendMessageService(ConversationPort conversationPort) {
        this.conversationPort = conversationPort;
    }

    @Override
    public Message execute(Command command) {
        String auteurNom = conversationPort.findAuteurNom(command.auteurId());

        Message message = Message.builder()
            .conversationId(command.conversationId())
            .auteurId(command.auteurId())
            .auteurNom(auteurNom)
            .contenu(command.contenu())
            .lu(false)
            .build();

        return conversationPort.saveMessage(message);
    }
}
