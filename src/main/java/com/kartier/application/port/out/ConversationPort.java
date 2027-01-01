package com.kartier.application.port.out;

import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Optional;
import java.util.UUID;

public interface ConversationPort {
    Conversation save(Conversation conversation);
    Optional<Conversation> findByClientAndPrestataire(UUID clientId, UUID prestataireId, UUID demandeId);

    /**
     * Une page des conversations où l'utilisateur est client ou prestataire, la plus récente d'abord (date de création, puis
     * identifiant décroissant), après le curseur de la pagination (#32, ADR 0013).
     */
    Tranche<Conversation> findByUserId(UUID userId, Pagination pagination);

    Optional<Conversation> findById(UUID id);
    Message saveMessage(Message message);

    /**
     * Une page des messages de la conversation, le plus récent d'abord (date d'envoi, puis identifiant décroissant), après
     * le curseur de la pagination : la première page contient les plus récents, la suivante ceux qui les précèdent (#32).
     */
    Tranche<Message> findMessages(UUID conversationId, Pagination pagination);

    String findAuteurNom(UUID auteurId);
}
