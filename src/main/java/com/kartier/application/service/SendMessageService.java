package com.kartier.application.service;

import com.kartier.application.port.in.SendMessageUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.exception.AccesConversationRefuseException;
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
        // Seul un participant écrit ; conversation inexistante et conversation d'autrui sont indiscernables (#22).
        conversationPort.findById(command.conversationId())
            .filter(conversation -> conversation.participe(command.auteurId()))
            .orElseThrow(AccesConversationRefuseException::new);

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
