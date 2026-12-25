package com.kartier.domain.model.audio;

import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.fake.MessagesVocaux.Mp3;
import com.kartier.domain.exception.MessageVocalInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Durée d'un MP3 (#12) : les trames Layer III sont parcourues une à une, sans croire l'en-tête Xing ni VBRI ; chaque
 * trame apporte 1 152 (MPEG-1) ou 576 (MPEG-2 et 2.5) échantillons. Entre les étiquettes de tête (ID3v2) et de fin
 * (APEv2, ID3v1), le fichier doit être une suite ininterrompue de trames.
 */
class MesureMp3Test {

    private static Duration mesurer(byte[] fichier) {
        return FormatAudio.MP3.mesurer(fichier);
    }

    @Nested
    @DisplayName("durée")
    class Duree {

        @Test
        @DisplayName("MPEG-1, 48 kHz : 2 500 trames de 1 152 échantillons = 60 s")
        void mpeg1() {
            assertThat(mesurer(MessagesVocaux.mp3(Duration.ofSeconds(60)))).isEqualTo(Duration.ofSeconds(60));
        }

        @Test
        @DisplayName("MPEG-1, 44,1 kHz, longueur de trame arrondie (417 octets) : 10 trames = 11 520 / 44 100 s")
        void mpeg1A44100() {
            byte[] mp3 = MessagesVocaux.mp3().trames(Mp3.mpeg1(128, 44_100), 10).construire();

            assertThat(Mp3.longueur(Mp3.mpeg1(128, 44_100))).isEqualTo(417);
            assertThat(mesurer(mp3)).isEqualTo(Duration.ofNanos(11_520L * 1_000_000_000 / 44_100));
        }

        @Test
        @DisplayName("trames avec octet de remplissage : longueur + 1, toujours 1 152 échantillons")
        void remplissage() {
            byte[] avec = Mp3.entete(3, 9, 0, 1);
            byte[] sans = Mp3.mpeg1(128, 44_100);
            byte[] mp3 = MessagesVocaux.mp3().trames(avec, 3).trames(sans, 2).trames(avec, 1).construire();

            assertThat(mesurer(mp3)).isEqualTo(Duration.ofNanos(6L * 1_152 * 1_000_000_000 / 44_100));
        }

        @Test
        @DisplayName("MPEG-2, 24 kHz : 576 échantillons par trame (72 × débit / fréquence octets)")
        void mpeg2() {
            byte[] mp3 = MessagesVocaux.mp3().trames(Mp3.mpeg2(8, 24_000), 2_500).construire();

            assertThat(Mp3.longueur(Mp3.mpeg2(8, 24_000))).isEqualTo(24);
            assertThat(mesurer(mp3)).isEqualTo(Duration.ofSeconds(60));
        }

        @Test
        @DisplayName("MPEG-2.5, 8 kHz : 576 échantillons par trame")
        void mpeg25() {
            byte[] mp3 = MessagesVocaux.mp3().trames(Mp3.mpeg25(8, 8_000), 100).construire();

            assertThat(mesurer(mp3)).isEqualTo(Duration.ofMillis(7_200));
        }

        @Test
        @DisplayName("débit variable d'une trame à l'autre : chaque longueur suivie, durée exacte")
        void debitVariable() {
            byte[] mp3 = MessagesVocaux.mp3()
                .trames(Mp3.mpeg1(32, 48_000), 7).trames(Mp3.mpeg1(320, 48_000), 5).trames(Mp3.mpeg1(64, 48_000), 8)
                .construire();

            assertThat(mesurer(mp3)).isEqualTo(Duration.ofMillis(20 * 24));
        }

        @Test
        @DisplayName("étiquettes ID3v2 (avec pied de page), APEv2 et ID3v1 : ignorées")
        void etiquettes() {
            byte[] mp3 = MessagesVocaux.mp3().id3v2(1_000, true).trames(Mp3.mpeg1(128, 48_000), 50)
                .apev2(300).id3v1().construire();
            byte[] apeSeule = MessagesVocaux.mp3().trames(Mp3.mpeg1(128, 48_000), 50).apev2(10).construire();

            assertThat(mesurer(mp3)).isEqualTo(Duration.ofMillis(1_200));
            assertThat(mesurer(apeSeule)).isEqualTo(Duration.ofMillis(1_200));
        }

        @Test
        @DisplayName("dernière trame tronquée : comptée entière (on ne sous-estime jamais)")
        void derniereTrameTronquee() {
            byte[] complet = MessagesVocaux.mp3().trames(Mp3.mpeg1(128, 48_000), 10).construire();

            assertThat(mesurer(Arrays.copyOf(complet, complet.length - 100))).isEqualTo(Duration.ofMillis(240));
        }
    }

    @Nested
    @DisplayName("structure du fichier")
    class Structure {

        @Test
        @DisplayName("octets étrangers entre deux trames : refusé (un lecteur se resynchroniserait plus loin)")
        void octetsEntreDeuxTrames() {
            byte[] mp3 = MessagesVocaux.mp3().trames(Mp3.mpeg1(128, 48_000), 5).octets(new byte[]{0, 0, 0, 0})
                .trames(Mp3.mpeg1(128, 48_000), 5000).construire();

            assertThatThrownBy(() -> mesurer(mp3))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier MP3 illisible : octets étrangers à une trame à la position 1920");
        }

        @Test
        @DisplayName("débit libre, débit interdit, fréquence réservée, version réservée, Layer I ou II : refusés")
        void entetesInvalides() {
            byte[][] entetes = {
                Mp3.entete(3, 0, 0, 0),
                Mp3.entete(3, 15, 0, 0),
                Mp3.entete(3, 9, 3, 0),
                Mp3.entete(1, 9, 0, 0),
                {(byte) 0xFF, (byte) 0xFF, (byte) 0x90, (byte) 0xC0},
                {(byte) 0xFF, (byte) 0xFD, (byte) 0x90, (byte) 0xC0}};
            for (byte[] entete : entetes) {
                byte[] mp3 = MessagesVocaux.concat(MessagesVocaux.mp3(Duration.ofMillis(240)), entete, new byte[400]);
                assertThatThrownBy(() -> mesurer(mp3)).as("en-tête %s", Arrays.toString(entete))
                    .isInstanceOf(MessageVocalInvalideException.class);
            }
        }

        @Test
        @DisplayName("changement de fréquence d'échantillonnage en cours de fichier : refusé")
        void frequenceVariable() {
            byte[] mp3 = MessagesVocaux.mp3().trames(Mp3.mpeg1(128, 48_000), 5).trames(Mp3.mpeg1(128, 44_100), 5).construire();

            assertThatThrownBy(() -> mesurer(mp3))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier MP3 illisible : fréquence d'échantillonnage variable");
        }

        @Test
        @DisplayName("étiquette ID3v2 seule, sans trame : refusé")
        void aucuneTrame() {
            assertThatThrownBy(() -> mesurer(MessagesVocaux.mp3().id3v2(100).construire()))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier MP3 illisible : aucune trame audio");
        }

        @Test
        @DisplayName("étiquette ID3v2 plus longue que le fichier, ou taille non « synchsafe » : refusé")
        void id3v2Invalide() {
            byte[] tropLongue = MessagesVocaux.concat(MessagesVocaux.ascii("ID3"), new byte[]{4, 0, 0, 0, 0, 0x7F, 0x7F}, new byte[10]);
            byte[] nonSynchsafe = MessagesVocaux.concat(MessagesVocaux.ascii("ID3"), new byte[]{4, 0, 0, 0, 0, 0, (byte) 0x80},
                MessagesVocaux.mp3(Duration.ofMillis(240)));

            assertThatThrownBy(() -> mesurer(tropLongue)).isInstanceOf(MessageVocalInvalideException.class);
            assertThatThrownBy(() -> mesurer(nonSynchsafe)).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("étiquette APEv2 annonçant une taille plus grande que le fichier : refusé")
        void apeInvalide() {
            byte[] mp3 = MessagesVocaux.mp3().trames(Mp3.mpeg1(128, 48_000), 2).apev2(10).construire();
            mp3[mp3.length - 32 + 12] = (byte) 0xFF;
            mp3[mp3.length - 32 + 13] = (byte) 0xFF;

            assertThatThrownBy(() -> mesurer(mp3)).isInstanceOf(MessageVocalInvalideException.class);
        }
    }
}
