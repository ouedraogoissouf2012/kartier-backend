package com.kartier.application.service;

import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.port.in.CheckConversationAccessUseCase.Query;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.model.Conversation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Autorise l'abonnement temps réel à une conversation (#22). */
class CheckConversationAccessServiceTest {

    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();

    private InMemoryConversationStore conversations;
    private CheckConversationAccessService service;

    @BeforeEach
    void setUp() {
        conversations = new InMemoryConversationStore();
        service = new CheckConversationAccessService(conversations);
        conversations.existe(Conversation.builder().id(CONVERSATION).clientId(CLIENT).prestataireId(PRESTATAIRE)
            .createdAt(LocalDateTime.of(2026, 3, 1, 9, 0)).build());
    }

    @Test
    @DisplayName("les deux participants ont accès")
    void participantsAutorises() {
        assertThatCode(() -> service.execute(new Query(CONVERSATION, CLIENT))).doesNotThrowAnyException();
        assertThatCode(() -> service.execute(new Query(CONVERSATION, PRESTATAIRE))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("un tiers est refusé")
    void tiersRefuse() {
        assertThatThrownBy(() -> service.execute(new Query(CONVERSATION, UUID.randomUUID())))
            .isInstanceOf(AccesConversationRefuseException.class);
    }

    @Test
    @DisplayName("conversation inexistante : même refus qu'un tiers (on n'apprend pas quels identifiants existent)")
    void conversationInexistante() {
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(AccesConversationRefuseException.class);
    }
}
