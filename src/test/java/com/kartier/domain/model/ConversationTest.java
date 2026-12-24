package com.kartier.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ConversationTest {

    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();

    @Test
    @DisplayName("le client et le prestataire participent à la conversation, personne d'autre (#22)")
    void participants() {
        Conversation conversation = Conversation.builder()
            .id(UUID.randomUUID()).clientId(CLIENT).prestataireId(PRESTATAIRE).build();

        assertThat(conversation.participe(CLIENT)).isTrue();
        assertThat(conversation.participe(PRESTATAIRE)).isTrue();
        assertThat(conversation.participe(UUID.randomUUID())).isFalse();
        assertThat(conversation.participe(null)).isFalse();
    }

    @Test
    @DisplayName("un participant absent (null) ne donne accès à personne")
    void participantAbsent() {
        Conversation conversation = Conversation.builder().id(UUID.randomUUID()).clientId(CLIENT).build();

        assertThat(conversation.participe(null)).isFalse();
        assertThat(conversation.participe(CLIENT)).isTrue();
    }
}
