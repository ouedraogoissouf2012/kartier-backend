package com.kartier.application.fake;

import com.kartier.application.fake.PagesEnMemoire.Sens;
import com.kartier.application.port.out.ConversationPort;
import com.kartier.application.port.out.LoadMessagePort;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Implémentation en mémoire de {@link ConversationPort} et {@link LoadMessagePort} (substitut LSP de
 * {@code ConversationPersistenceAdapter}). Elle reproduit le contrat des requêtes réelles :
 * <ul>
 *   <li>conversations où l'utilisateur est client OU prestataire, les plus récentes d'abord, par pages (#32) ;</li>
 *   <li>messages d'une conversation du plus récent au plus ancien, par pages (#32) ;</li>
 *   <li>conversation existante : même client et même prestataire, et même demande si une demande
 *       est précisée ({@code :demandeId IS NULL OR c.demandeId = :demandeId}) ; la requête réelle
 *       échoue si plusieurs conversations correspondent, ce substitut aussi ;</li>
 *   <li>nom d'un auteur inconnu : « Inconnu » ; un message enregistré est toujours non lu, et garde son texte ou
 *       son audio et sa date ;</li>
 *   <li>un message se retrouve par son identifiant, quelle que soit sa conversation.</li>
 * </ul>
 */
public class InMemoryConversationStore implements ConversationPort, LoadMessagePort {

    private final List<Conversation> conversations = new ArrayList<>();
    private final List<Message> messages = new ArrayList<>();
    private final Map<UUID, String> noms = new HashMap<>();
    private final List<Conversation> creees = new ArrayList<>();
    private final List<Message> envoyes = new ArrayList<>();

    public void existe(Conversation conversation) {
        conversations.add(conversation);
    }

    public void existe(Message message) {
        messages.add(message);
    }

    /** Déclare le nom d'un utilisateur, tel que le renverrait la table {@code users}. */
    public void nomme(UUID userId, String nom) {
        noms.put(userId, nom);
    }

    @Override
    public Tranche<Conversation> findByUserId(UUID userId, Pagination pagination) {
        List<Conversation> siennes = conversations.stream()
            .filter(c -> userId.equals(c.getClientId()) || userId.equals(c.getPrestataireId()))
            .toList();
        return PagesEnMemoire.page(siennes, Conversation::getCreatedAt, Conversation::getId, Sens.DECROISSANT, pagination);
    }

    @Override
    public Tranche<Message> findMessages(UUID conversationId, Pagination pagination) {
        List<Message> siens = messages.stream().filter(m -> conversationId.equals(m.getConversationId())).toList();
        return PagesEnMemoire.page(siens, Message::getCreatedAt, Message::getId, Sens.DECROISSANT, pagination);
    }

    @Override
    public Conversation save(Conversation conversation) {
        Conversation persistee = Conversation.builder()
            .id(UUID.randomUUID())
            .demandeId(conversation.getDemandeId())
            .clientId(conversation.getClientId())
            .clientNom(conversation.getClientNom())
            .prestataireId(conversation.getPrestataireId())
            .prestataireNom(conversation.getPrestataireNom())
            .build();
        conversations.add(persistee);
        creees.add(persistee);
        return persistee;
    }

    @Override
    public Optional<Conversation> findByClientAndPrestataire(UUID clientId, UUID prestataireId, UUID demandeId) {
        List<Conversation> correspondantes = conversations.stream()
            .filter(c -> clientId.equals(c.getClientId()) && prestataireId.equals(c.getPrestataireId()))
            .filter(c -> demandeId == null || demandeId.equals(c.getDemandeId()))
            .toList();
        if (correspondantes.size() > 1) {
            throw new IllegalStateException("plusieurs conversations correspondent (la requête réelle échoue aussi)");
        }
        return correspondantes.stream().findFirst();
    }

    @Override
    public Optional<Conversation> findById(UUID id) {
        return conversations.stream().filter(c -> id.equals(c.getId())).findFirst();
    }

    @Override
    public Message saveMessage(Message message) {
        Message persiste = Message.builder()
            .id(UUID.randomUUID())
            .conversationId(message.getConversationId())
            .auteurId(message.getAuteurId())
            .auteurNom(message.getAuteurNom())
            .contenu(message.getContenu())
            .audio(message.getAudio())
            .lu(false)
            .createdAt(message.getCreatedAt())
            .build();
        messages.add(persiste);
        envoyes.add(persiste);
        return persiste;
    }

    @Override
    public Optional<Message> findMessageById(UUID messageId) {
        return messages.stream().filter(m -> messageId.equals(m.getId())).findFirst();
    }

    @Override
    public String findAuteurNom(UUID auteurId) {
        return noms.getOrDefault(auteurId, "Inconnu");
    }

    /** Conversations créées par {@link #save}. */
    public List<Conversation> creees() {
        return List.copyOf(creees);
    }

    /** Messages enregistrés par {@link #saveMessage}. */
    public List<Message> envoyes() {
        return List.copyOf(envoyes);
    }
}
