package com.kartier.application.service;

import com.kartier.application.port.in.GetMessagesUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GetMessagesService implements GetMessagesUseCase {

    private final ConversationPort conversationPort;

    public GetMessagesService(ConversationPort conversationPort) {
        this.conversationPort = conversationPort;
    }

    @Override
    public Tranche<Message> execute(Query query) {
        // Seul un participant lit ; conversation inexistante et conversation d'autrui sont indiscernables (#22).
        conversationPort.findById(query.conversationId())
            .filter(conversation -> conversation.participe(query.lecteurId()))
            .orElseThrow(AccesConversationRefuseException::new);

        // Lue du plus récent au plus ancien (#32), chaque page est rendue dans l'ordre chronologique : le client l'affiche
        // telle quelle et y ajoute à la fin les messages reçus en temps réel.
        return conversationPort.findMessages(query.conversationId(), query.pagination()).inversee();
    }
}
