package com.kartier.application.service;

import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.domain.model.Conversation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GetConversationsServiceTest {

    private static final UUID MOI = UUID.randomUUID();
    private static final UUID AUTRE = UUID.randomUUID();
    private static final UUID TIERS = UUID.randomUUID();

    private InMemoryConversationStore store;
    private GetConversationsService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryConversationStore();
        service = new GetConversationsService(store);
    }

    @Test
    @DisplayName("renvoie les conversations où l'utilisateur est client ou prestataire, les plus récentes d'abord")
    void renvoieMesConversations() {
        Conversation commeClient = conversation(MOI, AUTRE, LocalDateTime.of(2026, 3, 1, 9, 0));
        Conversation commePrestataire = conversation(AUTRE, MOI, LocalDateTime.of(2026, 3, 2, 9, 0));
        store.existe(commeClient);
        store.existe(commePrestataire);
        store.existe(conversation(AUTRE, TIERS, LocalDateTime.of(2026, 3, 3, 9, 0)));

        assertThat(service.execute(MOI)).containsExactly(commePrestataire, commeClient);
    }

    @Test
    @DisplayName("utilisateur sans conversation : liste vide")
    void aucuneConversation() {
        store.existe(conversation(AUTRE, TIERS, LocalDateTime.of(2026, 3, 3, 9, 0)));

        assertThat(service.execute(MOI)).isEmpty();
    }

    private static Conversation conversation(UUID client, UUID prestataire, LocalDateTime creee) {
        return Conversation.builder()
            .id(UUID.randomUUID())
            .clientId(client)
            .prestataireId(prestataire)
            .createdAt(creee)
            .build();
    }
}
