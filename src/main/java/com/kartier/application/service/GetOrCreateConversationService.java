package com.kartier.application.service;

import com.kartier.application.port.in.GetOrCreateConversationUseCase;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.model.Conversation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class GetOrCreateConversationService implements GetOrCreateConversationUseCase {

    private final ConversationPort conversationPort;
    private final LoadUserPort loadUserPort;

    public GetOrCreateConversationService(ConversationPort conversationPort, LoadUserPort loadUserPort) {
        this.conversationPort = conversationPort;
        this.loadUserPort = loadUserPort;
    }

    @Override
    public Conversation execute(Command command) {
        return conversationPort
            .findByClientAndPrestataire(command.clientId(), command.prestataireId(), command.demandeId())
            .orElseGet(() -> {
                String clientNom = loadUserPort.findById(command.clientId())
                    .map(u -> u.getNom()).orElse("Inconnu");
                String prestaNom = loadUserPort.findById(command.prestataireId())
                    .map(u -> u.getNom()).orElse("Inconnu");

                Conversation conv = Conversation.builder()
                    .clientId(command.clientId())
                    .clientNom(clientNom)
                    .prestataireId(command.prestataireId())
                    .prestataireNom(prestaNom)
                    .demandeId(command.demandeId())
                    .build();

                return conversationPort.save(conv);
            });
    }
}
