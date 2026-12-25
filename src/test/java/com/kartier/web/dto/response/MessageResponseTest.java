package com.kartier.web.dto.response;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.TypeMessage;
import com.kartier.domain.model.audio.FormatAudio;
import com.kartier.domain.model.audio.ReferenceAudio;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ce qu'un client reçoit d'un message (#12), en REST comme en STOMP. Un client qui ne lit que {@code contenu} (écrit
 * avant les messages vocaux) continue de fonctionner : pour un message vocal, {@code contenu} porte un texte de repli
 * lisible au lieu de {@code null}. La clé du fichier n'apparaît jamais.
 */
class MessageResponseTest {

    private static final UUID ID = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final LocalDateTime DATE = LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_000);

    private final ObjectMapper json = JsonMapper.builder().addModule(new JavaTimeModule()).build();

    @Test
    @DisplayName("texte : champs inchangés, type TEXT, aucun audio")
    void texte() {
        Message message = Message.builder().id(ID).conversationId(UUID.randomUUID()).auteurId(UUID.randomUUID())
            .auteurNom("Awa").contenu("Bonjour").lu(true).createdAt(DATE).build();

        MessageResponse reponse = MessageResponse.from(message);

        assertThat(reponse.id()).isEqualTo(ID);
        assertThat(reponse.conversationId()).isEqualTo(message.getConversationId());
        assertThat(reponse.auteurId()).isEqualTo(message.getAuteurId());
        assertThat(reponse.auteurNom()).isEqualTo("Awa");
        assertThat(reponse.contenu()).isEqualTo("Bonjour");
        assertThat(reponse.lu()).isTrue();
        assertThat(reponse.createdAt()).isEqualTo(DATE);
        assertThat(reponse.type()).isEqualTo(TypeMessage.TEXT);
        assertThat(reponse.audio()).isNull();
    }

    @Test
    @DisplayName("vocal : type AUDIO, texte de repli dans « contenu », durée, format, type MIME et chemin d'écoute de l'API")
    void vocal() {
        MessageResponse reponse = MessageResponse.from(vocal(Duration.ofMillis(12_345), FormatAudio.OGG));

        assertThat(reponse.type()).isEqualTo(TypeMessage.AUDIO);
        assertThat(reponse.contenu()).isEqualTo("Message vocal (0:12)");
        assertThat(reponse.audio().dureeMs()).isEqualTo(12_345);
        assertThat(reponse.audio().format()).isEqualTo(FormatAudio.OGG);
        assertThat(reponse.audio().typeMime()).isEqualTo("audio/ogg");
        assertThat(reponse.audio().url()).isEqualTo("/api/v1/messages/audio/" + ID);
    }

    @ParameterizedTest(name = "{0} ms → « {1} »")
    @CsvSource({"1, 0:01", "999, 0:01", "1000, 0:01", "9999, 0:09", "12345, 0:12", "59999, 0:59", "60000, 1:00", "60500, 1:00"})
    @DisplayName("durée affichée dans le texte de repli : secondes entières, au moins 1 s")
    void dureeAffichee(long millis, String affichage) {
        assertThat(MessageResponse.from(vocal(Duration.ofMillis(millis), FormatAudio.M4A)).contenu())
            .isEqualTo("Message vocal (" + affichage + ")");
    }

    @Test
    @DisplayName("JSON d'un message vocal : la clé du fichier n'apparaît nulle part")
    void cleAbsenteDuJson() throws Exception {
        String serialise = json.writeValueAsString(MessageResponse.from(vocal(Duration.ofSeconds(3), FormatAudio.MP3)));

        assertThat(serialise).doesNotContain(CLE).doesNotContain("cle");
        assertThat(json.readTree(serialise).get("audio").get("url").asText()).isEqualTo("/api/v1/messages/audio/" + ID);
    }

    private static Message vocal(Duration duree, FormatAudio format) {
        return Message.builder().id(ID).conversationId(UUID.randomUUID()).auteurId(UUID.randomUUID()).auteurNom("Awa")
            .audio(new ReferenceAudio(CLE, format, duree)).createdAt(DATE).build();
    }
}
