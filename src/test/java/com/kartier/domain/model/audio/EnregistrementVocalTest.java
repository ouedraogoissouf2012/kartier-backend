package com.kartier.domain.model.audio;

import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.fake.MessagesVocaux.Mp3;
import com.kartier.application.fake.PiecesIdentite;
import com.kartier.domain.exception.MessageVocalInvalideException;
import com.kartier.domain.exception.MessageVocalTropVolumineuxException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Un message vocal reçu (#12) : non vide, 2 Mio au plus, d'un format reconnu à ses octets, et d'une durée mesurée par
 * le serveur d'au plus 60 s (plus une marge de 0,5 s pour le remplissage des encodeurs et l'arrêt du minuteur).
 */
class EnregistrementVocalTest {

    @Nested
    @DisplayName("accepté")
    class Accepte {

        @Test
        @DisplayName("M4A, Ogg Opus et MP3 : format et durée mesurés, contenu conservé à l'octet près")
        void troisFormats() {
            byte[] m4a = MessagesVocaux.m4a(Duration.ofMillis(12_345));
            byte[] ogg = MessagesVocaux.oggOpus(Duration.ofSeconds(8));
            byte[] mp3 = MessagesVocaux.mp3(Duration.ofMillis(4_800));

            EnregistrementVocal enM4a = EnregistrementVocal.depuis(m4a);
            EnregistrementVocal enOgg = EnregistrementVocal.depuis(ogg);
            EnregistrementVocal enMp3 = EnregistrementVocal.depuis(mp3);

            assertThat(enM4a.format()).isEqualTo(FormatAudio.M4A);
            assertThat(enM4a.duree()).isEqualTo(Duration.ofMillis(12_345));
            assertThat(enM4a.contenu()).isEqualTo(m4a);
            assertThat(enM4a.taille()).isEqualTo(m4a.length);
            assertThat(enOgg.format()).isEqualTo(FormatAudio.OGG);
            assertThat(enOgg.duree()).isEqualTo(Duration.ofSeconds(8));
            assertThat(enMp3.format()).isEqualTo(FormatAudio.MP3);
            assertThat(enMp3.duree()).isEqualTo(Duration.ofMillis(4_800));
        }

        @Test
        @DisplayName("60 s exactement : accepté")
        void soixanteSecondes() {
            assertThat(EnregistrementVocal.depuis(MessagesVocaux.oggOpus(Duration.ofSeconds(60))).duree())
                .isEqualTo(Duration.ofSeconds(60));
        }

        @Test
        @DisplayName("60,5 s exactement (fin de la marge d'encodage) : accepté")
        void finDeLaMarge() {
            assertThat(EnregistrementVocal.DUREE_MAX).isEqualTo(Duration.ofSeconds(60));
            assertThat(EnregistrementVocal.DUREE_MESUREE_MAX).isEqualTo(Duration.ofMillis(60_500));

            assertThat(EnregistrementVocal.depuis(MessagesVocaux.oggOpus(Duration.ofMillis(60_500))).duree())
                .isEqualTo(Duration.ofMillis(60_500));
            assertThat(EnregistrementVocal.depuis(MessagesVocaux.m4a(Duration.ofMillis(60_500))).duree())
                .isEqualTo(Duration.ofMillis(60_500));
        }

        @Test
        @DisplayName("2 Mio exactement : accepté (MP3 de 60 s complété par une étiquette ID3v2)")
        void deuxMioExactement() {
            int trames = 2_500;
            int tailleTrames = trames * Mp3.longueur(Mp3.mpeg1(128, 48_000));
            int corpsId3 = (int) EnregistrementVocal.TAILLE_MAX_OCTETS - tailleTrames - 10;
            byte[] mp3 = MessagesVocaux.mp3().id3v2(corpsId3).trames(Mp3.mpeg1(128, 48_000), trames).construire();

            assertThat(mp3).hasSize(2 * 1024 * 1024);
            assertThat(EnregistrementVocal.depuis(mp3).duree()).isEqualTo(Duration.ofSeconds(60));
        }

        @Test
        @DisplayName("une durée au-dessous de la milliseconde est arrondie à la milliseconde supérieure")
        void arrondiALaMilliseconde() {
            byte[] mp3 = MessagesVocaux.mp3().trames(Mp3.mpeg1(128, 44_100), 10).construire();

            assertThat(EnregistrementVocal.depuis(mp3).duree()).isEqualTo(Duration.ofMillis(262));
        }

        @Test
        @DisplayName("le contenu est copié à l'entrée et à la sortie : modifier un tableau ne modifie pas l'enregistrement")
        void immuable() {
            byte[] ogg = MessagesVocaux.oggOpus(Duration.ofSeconds(1));
            byte[] original = ogg.clone();
            EnregistrementVocal enregistrement = EnregistrementVocal.depuis(ogg);

            ogg[0] = 0;
            enregistrement.contenu()[1] = 0;

            assertThat(enregistrement.contenu()).isEqualTo(original);
        }
    }

    @Nested
    @DisplayName("refusé")
    class Refuse {

        @Test
        @DisplayName("vide ou absent : 400 « vide »")
        void vide() {
            assertThatThrownBy(() -> EnregistrementVocal.depuis(new byte[0]))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Le message vocal est vide");
            assertThatThrownBy(() -> EnregistrementVocal.depuis(null))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Le message vocal est vide");
        }

        @Test
        @DisplayName("2 Mio + 1 octet : trop volumineux (413), avant toute analyse du contenu")
        void tropVolumineux() {
            byte[] contenu = new byte[(int) EnregistrementVocal.TAILLE_MAX_OCTETS + 1];

            assertThatThrownBy(() -> EnregistrementVocal.depuis(contenu))
                .isInstanceOf(MessageVocalTropVolumineuxException.class)
                .hasMessage("Le message vocal dépasse la taille maximale de 2 Mo");
        }

        @Test
        @DisplayName("exécutable, image, PDF : format non accepté")
        void formatNonAccepte() {
            for (byte[] contenu : List.of(MessagesVocaux.executable(), PiecesIdentite.png(), PiecesIdentite.pdf())) {
                assertThatThrownBy(() -> EnregistrementVocal.depuis(contenu))
                    .isInstanceOf(MessageVocalInvalideException.class)
                    .isNotInstanceOf(MessageVocalTropVolumineuxException.class)
                    .hasMessage("Format non accepté : le message vocal doit être un fichier M4A (AAC), Ogg (Opus) ou MP3");
            }
        }

        @Test
        @DisplayName("60,5 s + 2,5 ms : refusé, avec la durée mesurée")
        void justeAuDela() {
            List<byte[]> paquets = new ArrayList<>(MessagesVocaux.paquetsDe20ms(Duration.ofMillis(60_500)));
            paquets.add(new byte[]{(byte) (16 << 3), 1});
            byte[] ogg = MessagesVocaux.ogg().paquetsAudio(paquets).construire();

            assertThatThrownBy(() -> EnregistrementVocal.depuis(ogg))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Le message vocal dépasse 60 secondes (durée mesurée : 60,6 s)");
        }

        @Test
        @DisplayName("61 s dans chaque format : refusé")
        void soixanteEtUneSecondes() {
            List<byte[]> fichiers = List.of(
                MessagesVocaux.m4a(Duration.ofSeconds(61)),
                MessagesVocaux.oggOpus(Duration.ofSeconds(61)),
                MessagesVocaux.mp3().trames(Mp3.mpeg2(8, 24_000), 2_542).construire());

            for (byte[] fichier : fichiers) {
                assertThatThrownBy(() -> EnregistrementVocal.depuis(fichier))
                    .isInstanceOf(MessageVocalInvalideException.class)
                    .hasMessageStartingWith("Le message vocal dépasse 60 secondes (durée mesurée : 61");
            }
        }

        @Test
        @DisplayName("durée démesurée (table de temps forgée) : refusé, sans afficher un nombre absurde")
        void demesuree() {
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 0)
                .piste(MessagesVocaux.Mp4.pisteAudio(1, new long[][]{{0xFFFF_FFFFL, 0xFFFF_FFFFL}, {0xFFFF_FFFFL, 0xFFFF_FFFFL}}))
                .construire();

            assertThatThrownBy(() -> EnregistrementVocal.depuis(m4a))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Le message vocal dépasse 60 secondes (durée mesurée : plus d'une heure)");
        }

        @Test
        @DisplayName("aucun échantillon audio (en-têtes seuls) : refusé")
        void sansSon() {
            byte[] ogg = MessagesVocaux.ogg().paquetsAudio(List.of()).construire();

            assertThatThrownBy(() -> EnregistrementVocal.depuis(ogg))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Le message vocal ne contient aucun échantillon audio");
        }

        @Test
        @DisplayName("structure illisible : refusé avec le format et la cause")
        void illisible() {
            byte[] m4a = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(1)).sansMvhd().construire();

            assertThatThrownBy(() -> EnregistrementVocal.depuis(m4a))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier M4A illisible : boîte « mvhd » absente");
        }
    }

    @Test
    @DisplayName("relu depuis le stockage : aucun contrôle (une règle future plus stricte ne rend rien illisible)")
    void relu() {
        byte[] contenu = MessagesVocaux.executable();

        EnregistrementVocal relu = EnregistrementVocal.relu(contenu, FormatAudio.OGG, Duration.ofSeconds(90));

        assertThat(relu.contenu()).isEqualTo(contenu);
        assertThat(relu.format()).isEqualTo(FormatAudio.OGG);
        assertThat(relu.duree()).isEqualTo(Duration.ofSeconds(90));
    }
}
