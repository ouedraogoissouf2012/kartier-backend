package com.kartier.application.service;

import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.port.in.SendMessageUseCase.Command;
import com.kartier.domain.model.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Non figé volontairement : l'auteur n'est pas encore contrôlé comme participant de la
 * conversation (#22).
 */
class SendMessageServiceTest {

    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final UUID AUTEUR = UUID.randomUUID();

    private InMemoryConversationStore conversations;
    private SendMessageService service;

    @BeforeEach
    void setUp() {
        conversations = new InMemoryConversationStore();
        service = new SendMessageService(conversations);
    }

    @Test
    @DisplayName("le message est enregistré non lu, avec la conversation, l'auteur et son nom")
    void enregistreLeMessage() {
        conversations.nomme(AUTEUR, "Awa Cliente");

        Message envoye = service.execute(new Command(CONVERSATION, AUTEUR, "Bonjour, êtes-vous disponible ?"));

        assertThat(conversations.envoyes()).singleElement().isSameAs(envoye);
        assertThat(envoye.getId()).isNotNull();
        assertThat(envoye.getConversationId()).isEqualTo(CONVERSATION);
        assertThat(envoye.getAuteurId()).isEqualTo(AUTEUR);
        assertThat(envoye.getAuteurNom()).isEqualTo("Awa Cliente");
        assertThat(envoye.getContenu()).isEqualTo("Bonjour, êtes-vous disponible ?");
        assertThat(envoye.isLu()).isFalse();
    }

    @Test
    @DisplayName("auteur introuvable : nommé « Inconnu »")
    void auteurInconnu() {
        Message envoye = service.execute(new Command(CONVERSATION, AUTEUR, "Bonjour"));

        assertThat(envoye.getAuteurNom()).isEqualTo("Inconnu");
    }
}
