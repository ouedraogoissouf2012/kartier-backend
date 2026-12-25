package com.kartier.domain.model.audio;

import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.fake.MessagesVocaux.Mp4;
import com.kartier.domain.exception.MessageVocalInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.kartier.application.fake.MessagesVocaux.u32;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Durée d'un M4A (#12) : la plus longue des durées que le fichier donne à ses lecteurs — celle du film ({@code mvhd}),
 * celle de chaque piste d'après sa table de temps ({@code stts}, ce que le lecteur parcourt) et celle de sa liste de
 * montage ({@code elst}). Aucune ne peut faire passer un fichier plus long que ce qu'il joue. Le fichier doit être un
 * conteneur MPEG-4 complet, non fragmenté, dont toutes les pistes sont de l'audio AAC.
 */
class MesureMp4Test {

    private static Duration mesurer(byte[] fichier) {
        return FormatAudio.M4A.mesurer(fichier);
    }

    @Nested
    @DisplayName("durée")
    class Duree {

        @Test
        @DisplayName("piste AAC à 44,1 kHz : 1 292 trames de 1 024 échantillons = 1 323 008 / 44 100 s")
        void aacA44100() {
            byte[] m4a = MessagesVocaux.mp4().film(44_100, 1_323_008)
                .piste(Mp4.pisteAudio(44_100, new long[][]{{1_292, 1_024}}))
                .construire();

            assertThat(mesurer(m4a)).isEqualTo(Duration.ofNanos(30_000_181_405L));
        }

        @Test
        @DisplayName("table de temps à plusieurs lignes : leur somme")
        void plusieursLignes() {
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 0)
                .piste(Mp4.pisteAudio(48_000, new long[][]{{100, 960}, {1, 480}, {10, 1_920}}))
                .construire();

            assertThat(mesurer(m4a)).isEqualTo(Duration.ofMillis(2_000 + 10 + 400));
        }

        @Test
        @DisplayName("film annoncé plus long que sa piste : la durée du film l'emporte")
        void filmPlusLong() {
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 61_000)
                .piste(Mp4.pisteAudio(1_000, new long[][]{{1, 10_000}}))
                .construire();

            assertThat(mesurer(m4a)).isEqualTo(Duration.ofSeconds(61));
        }

        @Test
        @DisplayName("table de temps plus longue que le film annoncé (en-tête menteur) : la table l'emporte")
        void tablePlusLongueQueLeFilm() {
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 10_000)
                .piste(Mp4.pisteAudio(1_000, new long[][]{{3_000, 20}}))
                .construire();

            assertThat(mesurer(m4a)).isEqualTo(Duration.ofSeconds(60));
        }

        @Test
        @DisplayName("liste de montage plus longue que la piste (segment répété) : la liste l'emporte")
        void listeDeMontagePlusLongue() {
            byte[] trak = Mp4.piste("soun", "mp4a", 1_000, 0, new long[][]{{1, 30_000}},
                Mp4.edts(0, new long[]{30_000, 0}, new long[]{30_000, 0}, new long[]{5_000, 0}));
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 30_000).piste(trak).construire();

            assertThat(mesurer(m4a)).isEqualTo(Duration.ofSeconds(65));
        }

        @Test
        @DisplayName("liste de montage en version 1 (durées sur 64 bits)")
        void listeDeMontageVersion1() {
            byte[] trak = Mp4.piste("soun", "mp4a", 1_000, 0, new long[][]{{1, 1_000}}, Mp4.edts(1, new long[]{2_500, 0}));
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 1_000).piste(trak).construire();

            assertThat(mesurer(m4a)).isEqualTo(Duration.ofMillis(2_500));
        }

        @Test
        @DisplayName("en-têtes en version 1 (dates et durées sur 64 bits)")
        void version1() {
            byte[] trak = Mp4.piste("soun", "mp4a", 1_000, 1, new long[][]{{1, 12_345}}, null);
            byte[] m4a = MessagesVocaux.mp4().versionMvhd(1).film(1_000, 12_345).piste(trak).construire();

            assertThat(mesurer(m4a)).isEqualTo(Duration.ofMillis(12_345));
        }

        @Test
        @DisplayName("durée du film « inconnue » (tous les bits à 1) : ignorée, la table de temps fait foi")
        void dureeInconnue() {
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 0xFFFF_FFFFL)
                .piste(Mp4.pisteAudio(1_000, new long[][]{{1, 4_000}}))
                .construire();

            assertThat(mesurer(m4a)).isEqualTo(Duration.ofSeconds(4));
        }

        @Test
        @DisplayName("deux pistes audio : la plus longue")
        void deuxPistes() {
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 0)
                .piste(Mp4.pisteAudio(1_000, new long[][]{{1, 4_000}}))
                .piste(Mp4.pisteAudio(8_000, new long[][]{{1, 56_000}}))
                .construire();

            assertThat(mesurer(m4a)).isEqualTo(Duration.ofSeconds(7));
        }

        @Test
        @DisplayName("table de temps démesurée (débordement sur 64 bits) : durée immense, jamais négative")
        void debordement() {
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 0)
                .piste(Mp4.pisteAudio(1, new long[][]{{0xFFFF_FFFFL, 0xFFFF_FFFFL}, {0xFFFF_FFFFL, 0xFFFF_FFFFL}}))
                .construire();

            assertThat(mesurer(m4a)).isGreaterThan(Duration.ofDays(365));
        }
    }

    @Nested
    @DisplayName("structure du conteneur")
    class Structure {

        @Test
        @DisplayName("« moov » avant ou après « mdat » (enregistreurs mobiles, « faststart ») : même durée")
        void ordreDesBoites() {
            byte[] apres = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(9)).construire();
            byte[] avant = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(9)).moovEnTete().construire();

            assertThat(mesurer(apres)).isEqualTo(Duration.ofSeconds(9));
            assertThat(mesurer(avant)).isEqualTo(Duration.ofSeconds(9));
        }

        @Test
        @DisplayName("dernière boîte de taille 0 (« jusqu'à la fin du fichier ») et boîte de taille sur 64 bits : acceptées")
        void taillesParticulieres() {
            byte[] tailleZero = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(2)).mdatJusquALaFin().construire();
            byte[] tailleLongue = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(2))
                .boiteRacine(Mp4.boiteLongue("free", new byte[32])).construire();

            assertThat(mesurer(tailleZero)).isEqualTo(Duration.ofSeconds(2));
            assertThat(mesurer(tailleLongue)).isEqualTo(Duration.ofSeconds(2));
        }

        @Test
        @DisplayName("piste vidéo : refusée, même accompagnée d'une piste audio")
        void pisteVideo() {
            byte[] video = Mp4.piste("vide", "avc1", 1_000, 0, new long[][]{{1, 5_000}}, null);
            byte[] m4a = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(5)).piste(video).construire();

            assertThatThrownBy(() -> mesurer(m4a))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier M4A illisible : piste « vide » : seul l'audio est accepté");
        }

        @Test
        @DisplayName("piste audio d'un autre codec que l'AAC (« mp4a ») : refusée")
        void autreCodec() {
            byte[] alac = Mp4.piste("soun", "alac", 1_000, 0, new long[][]{{1, 5_000}}, null);
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 5_000).piste(alac).construire();

            assertThatThrownBy(() -> mesurer(m4a))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier M4A illisible : codec « alac » : seul l'AAC (« mp4a ») est accepté");
        }

        @Test
        @DisplayName("MP4 fragmenté (« mvex » dans « moov », ou « moof ») : refusé, sa durée serait ailleurs")
        void fragmente() {
            byte[] mvex = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(1)).boiteDansMoov(Mp4.boite("mvex", new byte[8])).construire();
            byte[] moof = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(1)).boiteRacine(Mp4.boite("moof", new byte[8])).construire();

            assertThatThrownBy(() -> mesurer(mvex)).isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier M4A illisible : MP4 fragmenté non accepté");
            assertThatThrownBy(() -> mesurer(moof)).isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier M4A illisible : MP4 fragmenté non accepté");
        }

        @Test
        @DisplayName("« ftyp » absent en tête, « moov » ou « mvhd » absent, aucune piste : refusés")
        void boitesObligatoires() {
            assertThatThrownBy(() -> mesurer(MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(1)).sansFtyp().construire()))
                .isInstanceOf(MessageVocalInvalideException.class);
            assertThatThrownBy(() -> mesurer(MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(1)).sansMoov().construire()))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier M4A illisible : boîte « moov » absente");
            assertThatThrownBy(() -> mesurer(MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(1)).sansMvhd().construire()))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier M4A illisible : boîte « mvhd » absente");
            assertThatThrownBy(() -> mesurer(MessagesVocaux.mp4().film(1_000, 1_000).construire()))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier M4A illisible : aucune piste");
        }

        @Test
        @DisplayName("deux « moov » : refusé (lequel le lecteur lirait-il ?)")
        void deuxMoov() {
            byte[] simple = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(1)).construire();
            byte[] secondMoov = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(50)).moovEnTete().construire();
            byte[] doublon = MessagesVocaux.concat(simple, java.util.Arrays.copyOfRange(secondMoov, 28, secondMoov.length));

            assertThatThrownBy(() -> mesurer(doublon)).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("octets hors de toute boîte après la dernière : refusé")
        void octetsEnTrop() {
            byte[] m4a = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(1)).queue(new byte[]{1, 2, 3}).construire();

            assertThatThrownBy(() -> mesurer(m4a)).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("fichier tronqué (boîte annoncée plus longue que le fichier) : refusé")
        void tronque() {
            byte[] complet = MessagesVocaux.mp4().dureeAudio(Duration.ofSeconds(1)).construire();
            byte[] tronque = java.util.Arrays.copyOf(complet, complet.length - 10);

            assertThatThrownBy(() -> mesurer(tronque))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessageStartingWith("Fichier M4A illisible : boîte");
        }

        @Test
        @DisplayName("boîte de taille inférieure à son en-tête : refusée (sinon le parcours ne progresserait pas)")
        void tailleInferieureALEnTete() {
            byte[] m4a = MessagesVocaux.concat(Mp4.ftyp(), u32(4), MessagesVocaux.ascii("free"));

            assertThatThrownBy(() -> mesurer(m4a)).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("échelle de temps nulle : refusée (division par zéro)")
        void echelleNulle() {
            byte[] m4a = MessagesVocaux.mp4().film(0, 1_000)
                .piste(Mp4.pisteAudio(1_000, new long[][]{{1, 1_000}}))
                .construire();
            byte[] pisteSansEchelle = MessagesVocaux.mp4().film(1_000, 1_000)
                .piste(Mp4.pisteAudio(0, new long[][]{{1, 1_000}}))
                .construire();

            assertThatThrownBy(() -> mesurer(m4a)).isInstanceOf(MessageVocalInvalideException.class)
                .hasMessageContaining("échelle de temps nulle");
            assertThatThrownBy(() -> mesurer(pisteSansEchelle)).isInstanceOf(MessageVocalInvalideException.class)
                .hasMessageContaining("échelle de temps nulle");
        }

        @Test
        @DisplayName("table de temps annonçant plus de lignes qu'elle n'en contient : refusée")
        void tableTronquee() {
            byte[] stts = Mp4.boitePleine("stts", 0, MessagesVocaux.concat(u32(1_000), u32(1), u32(1_000)));
            byte[] stbl = Mp4.boite("stbl", Mp4.stsd("mp4a"), stts);
            byte[] trak = Mp4.boite("trak", Mp4.boite("mdia", Mp4.mdhd(0, 1_000, 1_000), Mp4.hdlr("soun"),
                Mp4.boite("minf", stbl)));
            byte[] m4a = MessagesVocaux.mp4().film(1_000, 1_000).piste(trak).construire();

            assertThatThrownBy(() -> mesurer(m4a)).isInstanceOf(MessageVocalInvalideException.class);
        }
    }
}
