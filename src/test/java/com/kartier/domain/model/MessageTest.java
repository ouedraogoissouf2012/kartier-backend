package com.kartier.domain.model;

import com.kartier.domain.model.audio.FormatAudio;
import com.kartier.domain.model.audio.ReferenceAudio;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Un message de chat est un texte ou un message vocal (#12), jamais les deux. */
class MessageTest {

    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final UUID AUTEUR = UUID.randomUUID();
    private static final LocalDateTime ENVOYE_LE = LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_789);
    private static final ReferenceAudio AUDIO =
        new ReferenceAudio("3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f", FormatAudio.OGG, Duration.ofMillis(4_200));

    @Test
    @DisplayName("message texte : type TEXT, son contenu, aucun audio, non lu, daté à la microseconde")
    void texte() {
        Message message = Message.texte(CONVERSATION, AUTEUR, "Awa", "Bonjour", ENVOYE_LE);

        assertThat(message.getType()).isEqualTo(TypeMessage.TEXT);
        assertThat(message.estVocal()).isFalse();
        assertThat(message.getContenu()).isEqualTo("Bonjour");
        assertThat(message.getAudio()).isNull();
        assertThat(message.getConversationId()).isEqualTo(CONVERSATION);
        assertThat(message.getAuteurId()).isEqualTo(AUTEUR);
        assertThat(message.getAuteurNom()).isEqualTo("Awa");
        assertThat(message.isLu()).isFalse();
        assertThat(message.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_000));
    }

    @Test
    @DisplayName("message vocal : type AUDIO, sa référence audio, aucun contenu texte, non lu, daté à la microseconde")
    void vocal() {
        Message message = Message.vocal(CONVERSATION, AUTEUR, "Awa", AUDIO, ENVOYE_LE);

        assertThat(message.getType()).isEqualTo(TypeMessage.AUDIO);
        assertThat(message.estVocal()).isTrue();
        assertThat(message.getAudio()).isEqualTo(AUDIO);
        assertThat(message.getContenu()).isNull();
        assertThat(message.isLu()).isFalse();
        assertThat(message.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_000));
    }

    @Test
    @DisplayName("le type découle de la présence de l'audio : un message construit sans audio est un texte")
    void typeParDefaut() {
        assertThat(Message.builder().contenu("Bonjour").build().getType()).isEqualTo(TypeMessage.TEXT);
        assertThat(Message.builder().audio(AUDIO).build().getType()).isEqualTo(TypeMessage.AUDIO);
    }

    @Test
    @DisplayName("un message vocal ne porte pas de texte ; un texte ou un audio est obligatoire selon le type")
    void invariants() {
        assertThatThrownBy(() -> Message.builder().contenu("légende").audio(AUDIO).build())
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> Message.texte(CONVERSATION, AUTEUR, "Awa", null, ENVOYE_LE))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Message.vocal(CONVERSATION, AUTEUR, "Awa", null, ENVOYE_LE))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Message.vocal(CONVERSATION, AUTEUR, "Awa", AUDIO, null))
            .isInstanceOf(NullPointerException.class);
    }
}
