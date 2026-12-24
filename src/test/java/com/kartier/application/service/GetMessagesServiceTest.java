package com.kartier.application.service;

import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.port.in.GetMessagesUseCase.Query;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetMessagesServiceTest {

    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final UUID AUTRE_CONVERSATION = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();

    private InMemoryConversationStore store;
    private GetMessagesService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryConversationStore();
        service = new GetMessagesService(store);
        store.existe(conversation(CONVERSATION));
        store.existe(conversation(AUTRE_CONVERSATION));
    }

    @Test
    @DisplayName("renvoie les messages de la conversation demandée, du plus ancien au plus récent")
    void renvoieLesMessagesDeLaConversation() {
        Message premier = message(CONVERSATION, 1);
        Message second = message(CONVERSATION, 2);
        store.existe(second);
        store.existe(premier);
        store.existe(message(AUTRE_CONVERSATION, 3));

        assertThat(service.execute(new Query(CONVERSATION, CLIENT, 0, 50))).containsExactly(premier, second);
    }

    @Test
    @DisplayName("le prestataire, autre participant, lit aussi la conversation")
    void prestataireLit() {
        Message premier = message(CONVERSATION, 1);
        store.existe(premier);

        assertThat(service.execute(new Query(CONVERSATION, PRESTATAIRE, 0, 50))).containsExactly(premier);
    }

    @Test
    @DisplayName("la page et la taille demandées sont transmises au port")
    void transmetLaPagination() {
        List<Message> cinq = IntStream.rangeClosed(1, 5).mapToObj(i -> message(CONVERSATION, i)).toList();
        cinq.forEach(store::existe);

        assertThat(service.execute(new Query(CONVERSATION, CLIENT, 1, 2))).containsExactly(cinq.get(2), cinq.get(3));
    }

    @Test
    @DisplayName("conversation sans message : liste vide")
    void aucunMessage() {
        assertThat(service.execute(new Query(CONVERSATION, CLIENT, 0, 50))).isEmpty();
    }

    @Test
    @DisplayName("un utilisateur étranger à la conversation ne lit rien : refus (#22)")
    void tiersRefuse() {
        store.existe(message(CONVERSATION, 1));

        assertThatThrownBy(() -> service.execute(new Query(CONVERSATION, UUID.randomUUID(), 0, 50)))
            .isInstanceOf(AccesConversationRefuseException.class);
    }

    @Test
    @DisplayName("conversation inexistante : même refus qu'un tiers")
    void conversationInexistante() {
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), CLIENT, 0, 50)))
            .isInstanceOf(AccesConversationRefuseException.class);
    }

    private static Conversation conversation(UUID id) {
        return Conversation.builder().id(id).clientId(CLIENT).prestataireId(PRESTATAIRE)
            .createdAt(LocalDateTime.of(2026, 3, 1, 9, 0)).build();
    }

    private static Message message(UUID conversation, int minute) {
        return Message.builder()
            .id(UUID.randomUUID())
            .conversationId(conversation)
            .auteurId(UUID.randomUUID())
            .contenu("message " + minute)
            .createdAt(LocalDateTime.of(2026, 3, 1, 9, minute))
            .build();
    }
}
