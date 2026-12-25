package com.kartier.domain.model.audio;

import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.fake.MessagesVocaux.Mp3;
import com.kartier.application.fake.PiecesIdentite;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static com.kartier.application.fake.MessagesVocaux.concat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le format d'un message vocal (#12) se reconnaît à ses octets, jamais au nom du fichier ni au type annoncé : un
 * exécutable renommé {@code .ogg} reste un exécutable.
 */
class FormatAudioTest {

    @Test
    @DisplayName("M4A : boîte « ftyp » en tête (taille sur 4 octets, puis « ftyp »)")
    void m4a() {
        assertThat(FormatAudio.detecter(MessagesVocaux.m4a(Duration.ofSeconds(3)))).contains(FormatAudio.M4A);
    }

    @Test
    @DisplayName("Ogg : « OggS » en tête")
    void ogg() {
        assertThat(FormatAudio.detecter(MessagesVocaux.oggOpus(Duration.ofSeconds(3)))).contains(FormatAudio.OGG);
    }

    @Test
    @DisplayName("MP3 : étiquette « ID3 » en tête")
    void mp3AvecId3() {
        assertThat(FormatAudio.detecter(MessagesVocaux.mp3(Duration.ofMillis(240)))).contains(FormatAudio.MP3);
    }

    @Test
    @DisplayName("MP3 sans étiquette : en-tête de trame Layer III valide en tête")
    void mp3SansEtiquette() {
        byte[] mp3 = MessagesVocaux.mp3().trames(Mp3.mpeg1(128, 48_000), 3).construire();

        assertThat(FormatAudio.detecter(mp3)).contains(FormatAudio.MP3);
    }

    @Test
    @DisplayName("une synchronisation de trame qui n'est pas du Layer III (AAC ADTS, Layer II) n'est pas un MP3")
    void synchronisationSansLayerIII() {
        byte[] adts = {(byte) 0xFF, (byte) 0xF1, 0x50, (byte) 0x80, 0, 0, 0, 0};
        byte[] layerII = {(byte) 0xFF, (byte) 0xFD, (byte) 0x90, (byte) 0xC0, 0, 0, 0, 0};

        assertThat(FormatAudio.detecter(adts)).isEmpty();
        assertThat(FormatAudio.detecter(layerII)).isEmpty();
    }

    @Test
    @DisplayName("exécutable, image, PDF, texte, octets nuls, vide ou null : aucun format")
    void autresContenus() {
        assertThat(FormatAudio.detecter(MessagesVocaux.executable())).isEmpty();
        assertThat(FormatAudio.detecter(PiecesIdentite.png())).isEmpty();
        assertThat(FormatAudio.detecter(PiecesIdentite.jpeg())).isEmpty();
        assertThat(FormatAudio.detecter(PiecesIdentite.pdf())).isEmpty();
        assertThat(FormatAudio.detecter("<html><script>alert(1)</script>".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(FormatAudio.detecter(new byte[64])).isEmpty();
        assertThat(FormatAudio.detecter(new byte[0])).isEmpty();
        assertThat(FormatAudio.detecter(null)).isEmpty();
    }

    @Test
    @DisplayName("signature trop courte ou décalée : aucun format (« ftyp » doit être aux octets 4 à 7)")
    void signaturesIncompletes() {
        assertThat(FormatAudio.detecter("Ogg".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(FormatAudio.detecter("ftyp".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(FormatAudio.detecter(concat(new byte[5], "ftypM4A ".getBytes(StandardCharsets.US_ASCII)))).isEmpty();
        assertThat(FormatAudio.detecter(new byte[]{(byte) 0xFF, (byte) 0xFB})).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(FormatAudio.class)
    @DisplayName("chaque format annonce un type MIME audio et une extension")
    void typeMimeEtExtension(FormatAudio format) {
        assertThat(format.typeMime()).startsWith("audio/");
        assertThat(format.extension()).matches("[a-z0-9]+");
    }

    @Test
    @DisplayName("types MIME : audio/mp4 (RFC 4337), audio/ogg (RFC 7845), audio/mpeg (RFC 3003)")
    void typesMime() {
        assertThat(FormatAudio.M4A.typeMime()).isEqualTo("audio/mp4");
        assertThat(FormatAudio.OGG.typeMime()).isEqualTo("audio/ogg");
        assertThat(FormatAudio.MP3.typeMime()).isEqualTo("audio/mpeg");
        assertThat(FormatAudio.M4A.extension()).isEqualTo("m4a");
        assertThat(FormatAudio.OGG.extension()).isEqualTo("ogg");
        assertThat(FormatAudio.MP3.extension()).isEqualTo("mp3");
    }
}
