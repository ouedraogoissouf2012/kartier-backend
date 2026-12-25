package com.kartier.application.service;

import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.fake.InMemoryStockageMessageVocal;
import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.port.in.EcouterMessageVocalUseCase.Query;
import com.kartier.domain.exception.AccesMessageRefuseException;
import com.kartier.domain.exception.MessageVocalIntrouvableException;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.audio.EnregistrementVocal;
import com.kartier.domain.model.audio.FormatAudio;
import com.kartier.domain.model.audio.ReferenceAudio;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Écoute d'un message vocal (#12) : seuls les participants de sa conversation l'écoutent. Message inexistant, message
 * d'une conversation d'autrui (texte ou vocal) : même refus, sans rien lire du stockage. Un participant qui demande
 * l'enregistrement d'un message texte apprend que ce n'est pas un message vocal.
 */
class EcouterMessageVocalServiceTest {

    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final UUID AUTRE_CONVERSATION = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID TIERS = UUID.randomUUID();
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final LocalDateTime ENVOYE_LE = LocalDateTime.of(2026, 12, 25, 10, 0);

    private InMemoryConversationStore conversations;
    private InMemoryStockageMessageVocal stockage;
    private EcouterMessageVocalService service;
    private byte[] ogg;
    private Message vocal;
    private Message texte;

    @BeforeEach
    void setUp() {
        conversations = new InMemoryConversationStore();
        stockage = new InMemoryStockageMessageVocal();
        service = new EcouterMessageVocalService(conversations, conversations, stockage);
        conversations.existe(conversation(CONVERSATION, CLIENT, PRESTATAIRE));
        conversations.existe(conversation(AUTRE_CONVERSATION, TIERS, PRESTATAIRE));
        ogg = MessagesVocaux.oggOpus(Duration.ofSeconds(3));
        stockage.existe(CLE, ogg);
        vocal = message(CONVERSATION, Message.builder()
            .audio(new ReferenceAudio(CLE, FormatAudio.OGG, Duration.ofMillis(3_000))));
        texte = message(CONVERSATION, Message.builder().contenu("Bonjour"));
        conversations.existe(vocal);
        conversations.existe(texte);
    }

    @Test
    @DisplayName("le client et le prestataire écoutent : contenu exact, format et durée enregistrés")
    void participantsEcoutent() {
        EnregistrementVocal pourLeClient = service.execute(new Query(vocal.getId(), CLIENT));
        EnregistrementVocal pourLePrestataire = service.execute(new Query(vocal.getId(), PRESTATAIRE));

        assertThat(pourLeClient.contenu()).isEqualTo(ogg);
        assertThat(pourLeClient.format()).isEqualTo(FormatAudio.OGG);
        assertThat(pourLeClient.duree()).isEqualTo(Duration.ofSeconds(3));
        assertThat(pourLePrestataire.contenu()).isEqualTo(ogg);
        assertThat(stockage.lectures()).containsExactly(CLE, CLE);
    }

    @Test
    @DisplayName("un tiers (participant d'une autre conversation) : refusé, rien n'est lu du stockage")
    void tiersRefuse() {
        assertThatThrownBy(() -> service.execute(new Query(vocal.getId(), TIERS)))
            .isInstanceOf(AccesMessageRefuseException.class)
            .hasMessage("Message inaccessible");

        assertThat(stockage.lectures()).isEmpty();
    }

    @Test
    @DisplayName("message inexistant : exactement le même refus qu'un message d'autrui")
    void messageInexistant() {
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(AccesMessageRefuseException.class)
            .hasMessage("Message inaccessible");

        assertThat(stockage.lectures()).isEmpty();
    }

    @Test
    @DisplayName("message texte d'une conversation d'autrui : même refus, le tiers n'apprend pas que c'est un texte")
    void texteDAutrui() {
        assertThatThrownBy(() -> service.execute(new Query(texte.getId(), TIERS)))
            .isInstanceOf(AccesMessageRefuseException.class);
    }

    @Test
    @DisplayName("message texte de sa propre conversation : « ce n'est pas un message vocal » (404), rien n'est lu")
    void textePourUnParticipant() {
        assertThatThrownBy(() -> service.execute(new Query(texte.getId(), CLIENT)))
            .isInstanceOf(MessageVocalIntrouvableException.class)
            .hasMessage("Ce message n'est pas un message vocal");

        assertThat(stockage.lectures()).isEmpty();
    }

    @Test
    @DisplayName("le contrôle porte sur la conversation du message, pas sur une autre : le participant d'une autre conversation est refusé")
    void conversationDuMessage() {
        Message vocalDAutrui = message(AUTRE_CONVERSATION, Message.builder()
            .audio(new ReferenceAudio(CLE, FormatAudio.OGG, Duration.ofSeconds(3))));
        conversations.existe(vocalDAutrui);

        assertThatThrownBy(() -> service.execute(new Query(vocalDAutrui.getId(), CLIENT)))
            .isInstanceOf(AccesMessageRefuseException.class);
        assertThat(service.execute(new Query(vocalDAutrui.getId(), TIERS)).contenu()).isEqualTo(ogg);
    }

    @Test
    @DisplayName("message dont la conversation n'existe plus : même refus")
    void conversationDisparue() {
        Message orphelin = message(UUID.randomUUID(), Message.builder()
            .audio(new ReferenceAudio(CLE, FormatAudio.OGG, Duration.ofSeconds(3))));
        conversations.existe(orphelin);

        assertThatThrownBy(() -> service.execute(new Query(orphelin.getId(), CLIENT)))
            .isInstanceOf(AccesMessageRefuseException.class);
    }

    @Test
    @DisplayName("lecteur absent (null) : refusé")
    void lecteurAbsent() {
        assertThatThrownBy(() -> service.execute(new Query(vocal.getId(), null)))
            .isInstanceOf(AccesMessageRefuseException.class);
    }

    private static Conversation conversation(UUID id, UUID client, UUID prestataire) {
        return Conversation.builder().id(id).clientId(client).prestataireId(prestataire)
            .createdAt(LocalDateTime.of(2026, 12, 1, 9, 0)).build();
    }

    private static Message message(UUID conversation, Message.Builder contenu) {
        return contenu.id(UUID.randomUUID()).conversationId(conversation).auteurId(CLIENT).createdAt(ENVOYE_LE).build();
    }
}
