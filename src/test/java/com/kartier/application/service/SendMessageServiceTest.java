package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.port.in.SendMessageUseCase.Command;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.TypeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SendMessageServiceTest {

    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final UUID AUTEUR = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_789);

    private InMemoryConversationStore conversations;
    private SendMessageService service;

    @BeforeEach
    void setUp() {
        conversations = new InMemoryConversationStore();
        service = new SendMessageService(conversations, new HorlogeDeTest(MAINTENANT));
        conversations.existe(Conversation.builder().id(CONVERSATION).clientId(AUTEUR).prestataireId(PRESTATAIRE)
            .createdAt(LocalDateTime.of(2026, 3, 1, 9, 0)).build());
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
        assertThat(envoye.getType()).isEqualTo(TypeMessage.TEXT);
        assertThat(envoye.getAudio()).isNull();
    }

    @Test
    @DisplayName("daté par l'horloge de l'application, à la microseconde : la réponse et la diffusion portent la date (#45)")
    void date() {
        Message envoye = service.execute(new Command(CONVERSATION, AUTEUR, "Bonjour"));

        assertThat(envoye.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_000));
    }

    @Test
    @DisplayName("le prestataire, autre participant, peut aussi écrire")
    void prestataireEcrit() {
        service.execute(new Command(CONVERSATION, PRESTATAIRE, "Oui, demain matin"));

        assertThat(conversations.envoyes()).singleElement().extracting(Message::getAuteurId).isEqualTo(PRESTATAIRE);
    }

    @Test
    @DisplayName("auteur introuvable : nommé « Inconnu »")
    void auteurInconnu() {
        Message envoye = service.execute(new Command(CONVERSATION, AUTEUR, "Bonjour"));

        assertThat(envoye.getAuteurNom()).isEqualTo("Inconnu");
    }

    @Test
    @DisplayName("un utilisateur étranger à la conversation ne peut pas y écrire : rien n'est enregistré (#22)")
    void tiersRefuse() {
        assertThatThrownBy(() -> service.execute(new Command(CONVERSATION, UUID.randomUUID(), "Message injecté")))
            .isInstanceOf(AccesConversationRefuseException.class);
        assertThat(conversations.envoyes()).isEmpty();
    }

    @Test
    @DisplayName("conversation inexistante : même refus qu'un tiers, rien n'est enregistré")
    void conversationInexistante() {
        assertThatThrownBy(() -> service.execute(new Command(UUID.randomUUID(), AUTEUR, "Bonjour")))
            .isInstanceOf(AccesConversationRefuseException.class);
        assertThat(conversations.envoyes()).isEmpty();
    }
}
