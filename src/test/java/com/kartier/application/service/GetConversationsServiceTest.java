package com.kartier.application.service;

import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.port.in.GetConversationsUseCase.Query;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

        assertThat(service.execute(new Query(MOI, Pagination.premiere())).elements())
            .containsExactly(commePrestataire, commeClient);
    }

    @Test
    @DisplayName("la pagination demandée est appliquée, côté client comme côté prestataire (#32)")
    void pagination() {
        Conversation commeClient = conversation(MOI, AUTRE, LocalDateTime.of(2026, 3, 1, 9, 0));
        Conversation commePrestataire = conversation(AUTRE, MOI, LocalDateTime.of(2026, 3, 2, 9, 0));
        store.existe(commeClient);
        store.existe(commePrestataire);

        Tranche<Conversation> page1 = service.execute(new Query(MOI, new Pagination(1, null)));
        Tranche<Conversation> page2 = service.execute(new Query(MOI, new Pagination(1, page1.suivant())));

        assertThat(page1.elements()).containsExactly(commePrestataire);
        assertThat(page2.elements()).containsExactly(commeClient);
        assertThat(page2.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("utilisateur sans conversation : page vide")
    void aucuneConversation() {
        store.existe(conversation(AUTRE, TIERS, LocalDateTime.of(2026, 3, 3, 9, 0)));

        assertThat(service.execute(new Query(MOI, Pagination.premiere())).elements()).isEmpty();
    }

    @Test
    @DisplayName("pagination obligatoire")
    void paginationObligatoire() {
        assertThatThrownBy(() -> new Query(MOI, null)).isInstanceOf(NullPointerException.class);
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
