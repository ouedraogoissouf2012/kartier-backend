package com.kartier.application.fake;

import com.kartier.application.port.out.ConversationPort;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implémentation en mémoire de {@link ConversationPort} pour les use cases de lecture.
 * Elle reproduit le contrat des requêtes réelles ({@code ConversationJpaRepository},
 * {@code MessageJpaRepository}) : conversations où l'utilisateur est client OU prestataire,
 * les plus récentes d'abord ; messages d'une conversation du plus ancien au plus récent, paginés.
 *
 * <p>Les opérations d'écriture ne sont pas encore simulées : elles échouent explicitement
 * plutôt que de répondre faux, et seront implémentées avec les tests des use cases qui les utilisent.
 */
public class InMemoryConversationStore implements ConversationPort {

    private final List<Conversation> conversations = new ArrayList<>();
    private final List<Message> messages = new ArrayList<>();

    public void existe(Conversation conversation) {
        conversations.add(conversation);
    }

    public void existe(Message message) {
        messages.add(message);
    }

    @Override
    public List<Conversation> findByUserId(UUID userId) {
        return conversations.stream()
            .filter(c -> userId.equals(c.getClientId()) || userId.equals(c.getPrestataireId()))
            .sorted(Comparator.comparing(Conversation::getCreatedAt).reversed())
            .toList();
    }

    @Override
    public List<Message> findMessages(UUID conversationId, int page, int size) {
        return messages.stream()
            .filter(m -> conversationId.equals(m.getConversationId()))
            .sorted(Comparator.comparing(Message::getCreatedAt))
            .skip((long) page * size)
            .limit(size)
            .toList();
    }

    @Override
    public Conversation save(Conversation conversation) {
        throw nonSimule("save");
    }

    @Override
    public Optional<Conversation> findByClientAndPrestataire(UUID clientId, UUID prestataireId, UUID demandeId) {
        throw nonSimule("findByClientAndPrestataire");
    }

    @Override
    public Optional<Conversation> findById(UUID id) {
        throw nonSimule("findById");
    }

    @Override
    public Message saveMessage(Message message) {
        throw nonSimule("saveMessage");
    }

    @Override
    public String findAuteurNom(UUID auteurId) {
        throw nonSimule("findAuteurNom");
    }

    private static UnsupportedOperationException nonSimule(String operation) {
        return new UnsupportedOperationException(operation + " n'est pas encore simulé par ce substitut");
    }
}
