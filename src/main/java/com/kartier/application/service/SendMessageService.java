package com.kartier.application.service;

import com.kartier.application.port.in.SendMessageUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.model.Message;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Envoi d'un message texte. Le message est daté par l'horloge de l'application, comme les messages vocaux (#12) :
 * la réponse et la diffusion temps réel portent la date enregistrée (#45 pour les messages).
 */
@Service
@Transactional
public class SendMessageService implements SendMessageUseCase {

    private final ConversationPort conversationPort;
    private final Clock horloge;

    public SendMessageService(ConversationPort conversationPort, Clock horloge) {
        this.conversationPort = conversationPort;
        this.horloge = horloge;
    }

    @Override
    public Message execute(Command command) {
        // Seul un participant écrit ; conversation inexistante et conversation d'autrui sont indiscernables (#22).
        conversationPort.findById(command.conversationId())
            .filter(conversation -> conversation.participe(command.auteurId()))
            .orElseThrow(AccesConversationRefuseException::new);

        String auteurNom = conversationPort.findAuteurNom(command.auteurId());

        Message message = Message.texte(command.conversationId(), command.auteurId(), auteurNom, command.contenu(),
            LocalDateTime.now(horloge));

        return conversationPort.saveMessage(message);
    }
}
