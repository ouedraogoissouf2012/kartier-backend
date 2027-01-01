package com.kartier.application.service;

import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.port.in.GetMessagesUseCase.Query;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Historique d'une conversation (#22, #32) : réservé à ses participants ; la première page contient les messages les plus
 * récents, chaque page est rendue dans l'ordre chronologique, et son curseur mène aux messages qui la précèdent.
 */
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
    @DisplayName("renvoie les messages de la conversation demandée, rendus du plus ancien au plus récent")
    void renvoieLesMessagesDeLaConversation() {
        Message premier = message(CONVERSATION, 1);
        Message second = message(CONVERSATION, 2);
        store.existe(second);
        store.existe(premier);
        store.existe(message(AUTRE_CONVERSATION, 3));

        Tranche<Message> lus = service.execute(new Query(CONVERSATION, CLIENT, Pagination.premiere()));

        assertThat(lus.elements()).containsExactly(premier, second);
        assertThat(lus.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("la première page contient les messages les PLUS RÉCENTS (avant #32 : les plus anciens), dans l'ordre chronologique")
    void premierePageLaPlusRecente() {
        List<Message> cinq = IntStream.rangeClosed(1, 5).mapToObj(i -> message(CONVERSATION, i)).toList();
        cinq.forEach(store::existe);

        Tranche<Message> page = service.execute(new Query(CONVERSATION, CLIENT, new Pagination(2, null)));

        assertThat(page.elements()).containsExactly(cinq.get(3), cinq.get(4));
        assertThat(page.suivant()).as("curseur : le plus ancien message rendu, d'où repartir vers le passé")
            .isEqualTo(new Curseur(cinq.get(3).getCreatedAt(), cinq.get(3).getId()));
    }

    @Test
    @DisplayName("en suivant les curseurs, on remonte le temps : chaque message une fois, chaque page chronologique")
    void remonterLeTemps() {
        List<Message> cinq = IntStream.rangeClosed(1, 5).mapToObj(i -> message(CONVERSATION, i)).toList();
        cinq.forEach(store::existe);

        Tranche<Message> page1 = service.execute(new Query(CONVERSATION, CLIENT, new Pagination(2, null)));
        Tranche<Message> page2 = service.execute(new Query(CONVERSATION, CLIENT, new Pagination(2, page1.suivant())));
        Tranche<Message> page3 = service.execute(new Query(CONVERSATION, CLIENT, new Pagination(2, page2.suivant())));

        assertThat(page1.elements()).containsExactly(cinq.get(3), cinq.get(4));
        assertThat(page2.elements()).containsExactly(cinq.get(1), cinq.get(2));
        assertThat(page3.elements()).containsExactly(cinq.get(0));
        assertThat(page3.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("le prestataire, autre participant, lit aussi la conversation")
    void prestataireLit() {
        Message premier = message(CONVERSATION, 1);
        store.existe(premier);

        assertThat(service.execute(new Query(CONVERSATION, PRESTATAIRE, Pagination.premiere())).elements())
            .containsExactly(premier);
    }

    @Test
    @DisplayName("conversation sans message : page vide")
    void aucunMessage() {
        assertThat(service.execute(new Query(CONVERSATION, CLIENT, Pagination.premiere())).elements()).isEmpty();
    }

    @Test
    @DisplayName("un utilisateur étranger à la conversation ne lit rien : refus (#22), avec ou sans curseur")
    void tiersRefuse() {
        Message message = message(CONVERSATION, 1);
        store.existe(message);
        Pagination suite = new Pagination(10, new Curseur(message.getCreatedAt().plusDays(1), UUID.randomUUID()));

        assertThatThrownBy(() -> service.execute(new Query(CONVERSATION, UUID.randomUUID(), Pagination.premiere())))
            .isInstanceOf(AccesConversationRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Query(CONVERSATION, UUID.randomUUID(), suite)))
            .isInstanceOf(AccesConversationRefuseException.class);
    }

    @Test
    @DisplayName("conversation inexistante : même refus qu'un tiers")
    void conversationInexistante() {
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), CLIENT, Pagination.premiere())))
            .isInstanceOf(AccesConversationRefuseException.class);
    }

    @Test
    @DisplayName("pagination obligatoire")
    void paginationObligatoire() {
        assertThatThrownBy(() -> new Query(CONVERSATION, CLIENT, null)).isInstanceOf(NullPointerException.class);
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
