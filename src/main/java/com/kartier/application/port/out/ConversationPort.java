package com.kartier.application.port.out;

import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationPort {
    Conversation save(Conversation conversation);
    Optional<Conversation> findByClientAndPrestataire(UUID clientId, UUID prestataireId, UUID demandeId);
    List<Conversation> findByUserId(UUID userId);
    Optional<Conversation> findById(UUID id);
    Message saveMessage(Message message);
    List<Message> findMessages(UUID conversationId, int page, int size);
    String findAuteurNom(UUID auteurId);
}
