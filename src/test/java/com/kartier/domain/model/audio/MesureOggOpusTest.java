package com.kartier.domain.model.audio;

import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.fake.MessagesVocaux.Ogg;
import com.kartier.application.fake.MessagesVocaux.Page;
import com.kartier.domain.exception.MessageVocalInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.kartier.application.fake.MessagesVocaux.concat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Durée d'un Ogg Opus (#12) : le nombre d'échantillons réellement présents, compté paquet par paquet d'après l'octet
 * de configuration de chacun (RFC 6716 § 3.1), moins le pré-saut annoncé par l'en-tête (RFC 7845 § 4.2), à 48 kHz.
 * Les positions de granule déclarées par l'encodeur ne sont pas crues. Le flux doit être un seul flux logique Opus,
 * sans octet hors des pages.
 */
class MesureOggOpusTest {

    private static Duration mesurer(byte[] fichier) {
        return FormatAudio.OGG.mesurer(fichier);
    }

    @Nested
    @DisplayName("durée")
    class Duree {

        @Test
        @DisplayName("501 paquets de 20 ms, pré-saut de 960 échantillons (un paquet) : 10 s exactement")
        void dixSecondes() {
            assertThat(mesurer(MessagesVocaux.oggOpus(Duration.ofSeconds(10)))).isEqualTo(Duration.ofSeconds(10));
        }

        @Test
        @DisplayName("le pré-saut est déduit : 1 paquet de 20 ms (960 échantillons) − 312 = 648 échantillons")
        void preSautDeduit() {
            byte[] ogg = MessagesVocaux.ogg().identification(Ogg.opusHead(312))
                .paquetsAudio(List.of(MessagesVocaux.paquetOpus20ms(10))).construire();

            assertThat(mesurer(ogg)).isEqualTo(Duration.ofNanos(648L * 1_000_000_000 / 48_000));
        }

        @Test
        @DisplayName("les positions de granule ne comptent pas : une dernière page qui annonce 1 s ne raccourcit rien")
        void granulesIgnorees() {
            List<Page> pages = MessagesVocaux.ogg().paquetsAudio(MessagesVocaux.paquetsDe20ms(Duration.ofSeconds(30))).pages();
            Page derniere = pages.get(pages.size() - 1);
            pages.set(pages.size() - 1, new Page(derniere.drapeaux(), 48_000 + Ogg.PRE_SAUT, derniere.serie(),
                derniere.sequence(), derniere.lacage(), derniere.corps()));

            assertThat(mesurer(Ogg.assembler(pages))).isEqualTo(Duration.ofSeconds(30));
        }

        @Test
        @DisplayName("durée de trame selon la configuration : SILK 10/20/40/60 ms, hybride 10/20 ms, CELT 2,5/5/10/20 ms")
        void tableDesConfigurations() {
            int[] millionsiemes = {
                10_000, 20_000, 40_000, 60_000, 10_000, 20_000, 40_000, 60_000, 10_000, 20_000, 40_000, 60_000,
                10_000, 20_000, 10_000, 20_000,
                2_500, 5_000, 10_000, 20_000, 2_500, 5_000, 10_000, 20_000, 2_500, 5_000, 10_000, 20_000, 2_500, 5_000, 10_000, 20_000};
            for (int configuration = 0; configuration < 32; configuration++) {
                byte[] paquet = {(byte) (configuration << 3), 1, 2, 3};
                List<byte[]> paquets = new ArrayList<>();
                for (int i = 0; i < 100; i++) {
                    paquets.add(paquet);
                }
                byte[] ogg = MessagesVocaux.ogg().identification(Ogg.opusHead(0)).paquetsAudio(paquets).construire();

                assertThat(mesurer(ogg)).as("configuration %d", configuration)
                    .isEqualTo(Duration.ofNanos(100L * millionsiemes[configuration] * 1_000));
            }
        }

        @Test
        @DisplayName("paquets à plusieurs trames : 2 trames (codes 1 et 2), M trames annoncées par le 2e octet (code 3)")
        void plusieursTrames() {
            byte celt20ms = (byte) (19 << 3);
            List<byte[]> paquets = List.of(
                new byte[]{(byte) (celt20ms | 1), 1, 1},
                new byte[]{(byte) (celt20ms | 2), 1, 1, 1},
                new byte[]{(byte) (celt20ms | 3), 3, 1, 1, 1},
                new byte[]{(byte) (celt20ms | 3), (byte) (0x80 | 0x40 | 6), 1, 1});
            byte[] ogg = MessagesVocaux.ogg().identification(Ogg.opusHead(0)).paquetsAudio(paquets).construire();

            assertThat(mesurer(ogg)).isEqualTo(Duration.ofMillis(40 + 40 + 60 + 120));
        }

        @Test
        @DisplayName("paquets plus longs que 255 octets et paquets coupés entre deux pages : comptés une fois chacun")
        void paquetsCoupes() {
            List<byte[]> paquets = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                paquets.add(MessagesVocaux.paquetOpus20ms(600));
            }
            byte[] ogg = MessagesVocaux.ogg().identification(Ogg.opusHead(0)).segmentsParPage(2).paquetsAudio(paquets).construire();

            assertThat(mesurer(ogg)).isEqualTo(Duration.ofSeconds(1));
        }

        @Test
        @DisplayName("paquet de longueur multiple de 255 (terminé par un laçage nul) : compté une fois")
        void paquetMultipleDe255() {
            List<byte[]> paquets = List.of(MessagesVocaux.paquetOpus20ms(509), MessagesVocaux.paquetOpus20ms(10));
            byte[] ogg = MessagesVocaux.ogg().identification(Ogg.opusHead(0)).paquetsAudio(paquets).construire();

            assertThat(mesurer(ogg)).isEqualTo(Duration.ofMillis(40));
        }

        @Test
        @DisplayName("pré-saut supérieur aux échantillons présents : durée nulle")
        void preSautSuperieur() {
            byte[] ogg = MessagesVocaux.ogg().identification(Ogg.opusHead(3_840))
                .paquetsAudio(List.of(MessagesVocaux.paquetOpus20ms(10))).construire();

            assertThat(mesurer(ogg)).isZero();
        }

        @Test
        @DisplayName("aucun paquet audio : durée nulle")
        void aucunPaquet() {
            assertThat(mesurer(MessagesVocaux.ogg().paquetsAudio(List.of()).construire())).isZero();
        }
    }

    @Nested
    @DisplayName("structure du flux")
    class Structure {

        @Test
        @DisplayName("Ogg Vorbis : refusé avec un message explicite (Opus uniquement)")
        void vorbis() {
            byte[] ogg = MessagesVocaux.ogg().identification(Ogg.vorbisIdentification())
                .commentaires(concat(new byte[]{3}, MessagesVocaux.ascii("vorbis"))).construire();

            assertThatThrownBy(() -> mesurer(ogg))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier Ogg illisible : codec Vorbis non accepté, seul Opus l'est");
        }

        @Test
        @DisplayName("autre codec (en-tête d'identification inconnu) : refusé")
        void autreCodec() {
            byte[] ogg = MessagesVocaux.ogg().identification(MessagesVocaux.ascii("Speex   0123456789abcdef")).construire();

            assertThatThrownBy(() -> mesurer(ogg))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier Ogg illisible : codec non accepté, seul Opus l'est");
        }

        @Test
        @DisplayName("en-tête Opus trop court, ou de version majeure inconnue : refusé")
        void enTeteOpusInvalide() {
            byte[] court = MessagesVocaux.ogg().identification(Arrays.copyOf(Ogg.opusHead(312), 12)).construire();
            byte[] tete = Ogg.opusHead(312);
            tete[8] = 0x10;
            byte[] version = MessagesVocaux.ogg().identification(tete).construire();

            assertThatThrownBy(() -> mesurer(court)).isInstanceOf(MessageVocalInvalideException.class);
            assertThatThrownBy(() -> mesurer(version)).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("en-tête de commentaires « OpusTags » absent : refusé")
        void sansCommentaires() {
            byte[] ogg = MessagesVocaux.ogg().sansCommentaires().paquetsAudio(MessagesVocaux.paquetsDe20ms(Duration.ofSeconds(1))).construire();

            assertThatThrownBy(() -> mesurer(ogg))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier Ogg illisible : en-tête « OpusTags » absent");
        }

        @Test
        @DisplayName("première page sans le drapeau de début de flux, ou drapeau de début sur une autre page : refusé")
        void debutDeFlux() {
            List<Page> pages = MessagesVocaux.ogg().paquetsAudio(MessagesVocaux.paquetsDe20ms(Duration.ofSeconds(1))).pages();
            List<Page> sansDebut = new ArrayList<>(pages);
            sansDebut.set(0, pages.get(0).avecDrapeaux(0));
            List<Page> deuxDebuts = new ArrayList<>(pages);
            deuxDebuts.set(2, pages.get(2).avecDrapeaux(0x02));

            assertThatThrownBy(() -> mesurer(Ogg.assembler(sansDebut))).isInstanceOf(MessageVocalInvalideException.class);
            assertThatThrownBy(() -> mesurer(Ogg.assembler(deuxDebuts))).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("page après la page de fin de flux : refusé")
        void pageApresLaFin() {
            List<Page> pages = new ArrayList<>(MessagesVocaux.ogg().paquetsAudio(MessagesVocaux.paquetsDe20ms(Duration.ofSeconds(2))).pages());
            pages.set(1, pages.get(1).avecDrapeaux(0x04));

            assertThatThrownBy(() -> mesurer(Ogg.assembler(pages))).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("deux flux multiplexés (numéros de série différents) : refusé")
        void plusieursFlux() {
            List<Page> pages = new ArrayList<>(MessagesVocaux.ogg().paquetsAudio(MessagesVocaux.paquetsDe20ms(Duration.ofSeconds(2))).pages());
            pages.set(2, pages.get(2).avecSerie(7));

            assertThatThrownBy(() -> mesurer(Ogg.assembler(pages)))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier Ogg illisible : plusieurs flux logiques");
        }

        @Test
        @DisplayName("numéro de séquence manquant ou répété : refusé (page perdue ou insérée)")
        void sequence() {
            List<Page> pages = new ArrayList<>(MessagesVocaux.ogg().paquetsAudio(MessagesVocaux.paquetsDe20ms(Duration.ofSeconds(2))).pages());
            pages.set(2, pages.get(2).avecSequence(5));

            assertThatThrownBy(() -> mesurer(Ogg.assembler(pages)))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier Ogg illisible : pages manquantes ou désordonnées");
        }

        @Test
        @DisplayName("octets entre deux pages, ou après la dernière : refusé (un lecteur pourrait y retrouver des pages)")
        void octetsHorsPages() {
            List<Page> pages = MessagesVocaux.ogg().paquetsAudio(MessagesVocaux.paquetsDe20ms(Duration.ofSeconds(2))).pages();
            byte[] entre = concat(pages.get(0).octets(), new byte[]{0, 0, 0}, Ogg.assembler(pages.subList(1, pages.size())));
            byte[] apres = concat(Ogg.assembler(pages), new byte[]{'O', 'g', 'g'});

            assertThatThrownBy(() -> mesurer(entre)).isInstanceOf(MessageVocalInvalideException.class);
            assertThatThrownBy(() -> mesurer(apres)).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("fichier tronqué au milieu d'une page, ou fin de fichier au milieu d'un paquet : refusé")
        void tronque() {
            byte[] complet = MessagesVocaux.oggOpus(Duration.ofSeconds(2));
            List<byte[]> paquets = List.of(MessagesVocaux.paquetOpus20ms(600));
            List<Page> pages = MessagesVocaux.ogg().segmentsParPage(2).paquetsAudio(paquets).pages();
            byte[] paquetInacheve = Ogg.assembler(pages.subList(0, pages.size() - 1));

            assertThatThrownBy(() -> mesurer(Arrays.copyOf(complet, complet.length - 5)))
                .isInstanceOf(MessageVocalInvalideException.class);
            assertThatThrownBy(() -> mesurer(paquetInacheve))
                .isInstanceOf(MessageVocalInvalideException.class)
                .hasMessage("Fichier Ogg illisible : dernier paquet inachevé");
        }

        @Test
        @DisplayName("page de suite sans paquet commencé, ou paquet commencé sans page de suite : refusé")
        void continuite() {
            List<Page> pages = new ArrayList<>(MessagesVocaux.ogg().segmentsParPage(2)
                .paquetsAudio(List.of(MessagesVocaux.paquetOpus20ms(600))).pages());
            int suite = pages.size() - 1;
            List<Page> sansDrapeau = new ArrayList<>(pages);
            sansDrapeau.set(suite, pages.get(suite).avecDrapeaux(pages.get(suite).drapeaux() & ~0x01));
            List<Page> drapeauEnTrop = new ArrayList<>(MessagesVocaux.ogg().paquetsAudio(MessagesVocaux.paquetsDe20ms(Duration.ofSeconds(1))).pages());
            drapeauEnTrop.set(2, drapeauEnTrop.get(2).avecDrapeaux(0x01));

            assertThatThrownBy(() -> mesurer(Ogg.assembler(sansDrapeau))).isInstanceOf(MessageVocalInvalideException.class);
            assertThatThrownBy(() -> mesurer(Ogg.assembler(drapeauEnTrop))).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("version de page inconnue : refusé")
        void versionDePage() {
            byte[] ogg = MessagesVocaux.oggOpus(Duration.ofSeconds(1));
            ogg[4] = 1;

            assertThatThrownBy(() -> mesurer(ogg)).isInstanceOf(MessageVocalInvalideException.class);
        }

        @Test
        @DisplayName("paquet audio vide, paquet de code 3 sans compte de trames ou à zéro trame, paquet de plus de 120 ms : refusé")
        void paquetsInvalides() {
            byte[] celt20ms3 = {(byte) ((19 << 3) | 3)};
            List<byte[]> invalides = List.of(
                new byte[0],
                celt20ms3,
                new byte[]{celt20ms3[0], 0, 1},
                new byte[]{celt20ms3[0], 7, 1});

            for (byte[] paquet : invalides) {
                byte[] ogg = MessagesVocaux.ogg().paquetsAudio(List.of(MessagesVocaux.paquetOpus20ms(4), paquet)).construire();
                assertThatThrownBy(() -> mesurer(ogg)).as("paquet %s", Arrays.toString(paquet))
                    .isInstanceOf(MessageVocalInvalideException.class);
            }
        }
    }
}
