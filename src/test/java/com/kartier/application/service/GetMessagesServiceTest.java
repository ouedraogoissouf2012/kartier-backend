package com.kartier.application.service;

import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.port.in.GetMessagesUseCase.Query;
import com.kartier.domain.model.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le contrôle « l'appelant participe-t-il à la conversation ? » n'existe pas encore (#22) :
 * ces tests ne figent volontairement pas son absence.
 */
class GetMessagesServiceTest {

    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final UUID AUTRE_CONVERSATION = UUID.randomUUID();

    private InMemoryConversationStore store;
    private GetMessagesService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryConversationStore();
        service = new GetMessagesService(store);
    }

    @Test
    @DisplayName("renvoie les messages de la conversation demandée, du plus ancien au plus récent")
    void renvoieLesMessagesDeLaConversation() {
        Message premier = message(CONVERSATION, 1);
        Message second = message(CONVERSATION, 2);
        store.existe(second);
        store.existe(premier);
        store.existe(message(AUTRE_CONVERSATION, 3));

        assertThat(service.execute(new Query(CONVERSATION, 0, 50))).containsExactly(premier, second);
    }

    @Test
    @DisplayName("la page et la taille demandées sont transmises au port")
    void transmetLaPagination() {
        List<Message> cinq = IntStream.rangeClosed(1, 5).mapToObj(i -> message(CONVERSATION, i)).toList();
        cinq.forEach(store::existe);

        assertThat(service.execute(new Query(CONVERSATION, 1, 2))).containsExactly(cinq.get(2), cinq.get(3));
    }

    @Test
    @DisplayName("conversation sans message : liste vide")
    void aucunMessage() {
        assertThat(service.execute(new Query(CONVERSATION, 0, 50))).isEmpty();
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
