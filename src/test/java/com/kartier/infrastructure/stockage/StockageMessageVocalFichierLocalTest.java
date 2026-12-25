package com.kartier.infrastructure.stockage;

import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.fake.PiecesIdentite;
import com.kartier.infrastructure.stockage.StockageDocumentFichierLocalTest.TransactionsSansRessource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Stockage des messages vocaux (#12) : même coffre que les pièces d'identité (#8) — clé UUID attribuée par le
 * stockage, contenu chiffré en AES-256-GCM, fichier lié à la transaction — avec son propre répertoire et sa propre
 * clé, dérivée de la clé maîtresse par HKDF. Ce qui est prouvé ici :
 * <ul>
 *   <li>un fichier écrit dans une transaction annulée (l'enregistrement du message a échoué) est effacé ;</li>
 *   <li>le contenu n'est jamais en clair sur le disque, et ne se lit pas avec la clé des pièces d'identité ;</li>
 *   <li>le répertoire par défaut est un sous-répertoire de celui des pièces d'identité : aucune variable de plus à
 *       fournir.</li>
 * </ul>
 */
class StockageMessageVocalFichierLocalTest {

    @TempDir
    Path racine;

    private Path repertoire;
    private byte[] cleMaitresse;
    private StockageMessageVocalFichierLocal stockage;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        repertoire = racine.resolve("audio");
        cleMaitresse = ChiffrementDocumentTest.cleAleatoire();
        stockage = new StockageMessageVocalFichierLocal(repertoire,
            new ChiffrementDocument(StockageMessageVocalFichierLocal.cleDerivee(cleMaitresse)));
        transaction = new TransactionTemplate(new TransactionsSansRessource());
    }

    @Nested
    @DisplayName("enregistrer et lire")
    class EnregistrerEtLire {

        @Test
        @DisplayName("transaction validée : un fichier nommé par un UUID aléatoire, chiffré, relu à l'identique")
        void enregistreEtRelit() throws IOException {
            byte[] ogg = MessagesVocaux.oggOpus(Duration.ofSeconds(2));

            String cle = transaction.execute(statut -> stockage.enregistrer(ogg));

            assertThat(UUID.fromString(cle).toString()).isEqualTo(cle);
            assertThat(UUID.fromString(cle).version()).isEqualTo(4);
            assertThat(fichiers()).containsExactly(repertoire.resolve(cle));
            byte[] surDisque = Files.readAllBytes(repertoire.resolve(cle));
            assertThat(contient(surDisque, Arrays.copyOf(ogg, 4))).as("« OggS » en clair sur le disque").isFalse();
            assertThat(stockage.lire(cle)).isEqualTo(ogg);
        }

        @Test
        @DisplayName("transaction annulée (enregistrement du message en échec) : le fichier écrit est effacé")
        void transactionAnnulee() throws IOException {
            String[] cle = new String[1];

            transaction.executeWithoutResult(statut -> {
                cle[0] = stockage.enregistrer(MessagesVocaux.m4a(Duration.ofSeconds(1)));
                assertThat(Files.exists(repertoire.resolve(cle[0]))).as("écrit pendant la transaction").isTrue();
                statut.setRollbackOnly();
            });

            assertThat(fichiers()).isEmpty();
        }

        @Test
        @DisplayName("transaction interrompue par une exception : le fichier écrit est effacé")
        void transactionEnEchec() throws IOException {
            assertThatThrownBy(() -> transaction.executeWithoutResult(statut -> {
                stockage.enregistrer(MessagesVocaux.mp3(Duration.ofMillis(240)));
                throw new IllegalStateException("contrainte violée à l'insertion du message");
            })).isInstanceOf(IllegalStateException.class);

            assertThat(fichiers()).isEmpty();
        }

        @Test
        @DisplayName("hors transaction : refusé, rien n'est écrit (personne ne pourrait effacer le fichier)")
        void horsTransaction() throws IOException {
            assertThatThrownBy(() -> stockage.enregistrer(MessagesVocaux.oggOpus(Duration.ofSeconds(1))))
                .isInstanceOf(IllegalStateException.class);
            assertThat(fichiers()).isEmpty();
        }

        @ParameterizedTest(name = "« {0} »")
        @NullAndEmptySource
        @ValueSource(strings = {"../secret", "/etc/passwd", "3F1C2B8E-6D4A-4C1E-9B7F-0A1B2C3D4E5F", "1-1-1-1-1", "message.ogg"})
        @DisplayName("clé qui n'est pas un UUID canonique : refusée avant tout accès disque")
        void cleNonCanonique(String cle) {
            assertThatThrownBy(() -> stockage.lire(cle)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("clé inconnue ou fichier altéré : illisible")
        void illisible() throws IOException {
            assertThatThrownBy(() -> stockage.lire(UUID.randomUUID().toString())).isInstanceOf(DocumentIllisibleException.class);

            String cle = transaction.execute(statut -> stockage.enregistrer(MessagesVocaux.oggOpus(Duration.ofSeconds(1))));
            Path fichier = repertoire.resolve(cle);
            byte[] octets = Files.readAllBytes(fichier);
            octets[octets.length / 2] ^= 0x01;
            Files.write(fichier, octets);

            assertThatThrownBy(() -> stockage.lire(cle)).isInstanceOf(DocumentIllisibleException.class);
        }
    }

    @Nested
    @DisplayName("séparation d'avec les pièces d'identité")
    class Separation {

        @Test
        @DisplayName("clé dérivée : ni la clé maîtresse, ni une valeur fixe ; stable pour une même clé maîtresse")
        void cleDerivee() {
            byte[] derivee = StockageMessageVocalFichierLocal.cleDerivee(cleMaitresse);

            assertThat(derivee).hasSize(32).isNotEqualTo(cleMaitresse);
            assertThat(StockageMessageVocalFichierLocal.cleDerivee(cleMaitresse)).isEqualTo(derivee);
            assertThat(StockageMessageVocalFichierLocal.cleDerivee(ChiffrementDocumentTest.cleAleatoire())).isNotEqualTo(derivee);
        }

        @Test
        @DisplayName("une pièce d'identité recopiée dans le coffre audio ne s'y lit pas, et inversement")
        void fichiersNonInterchangeables() throws IOException {
            StockageDocumentFichierLocal kyc = new StockageDocumentFichierLocal(racine.resolve("kyc"), new ChiffrementDocument(cleMaitresse));
            String clePiece = transaction.execute(statut -> kyc.enregistrer(PiecesIdentite.png()));
            String cleAudio = transaction.execute(statut -> stockage.enregistrer(MessagesVocaux.oggOpus(Duration.ofSeconds(1))));

            Files.copy(racine.resolve("kyc").resolve(clePiece), repertoire.resolve(clePiece));
            Files.copy(repertoire.resolve(cleAudio), racine.resolve("kyc").resolve(cleAudio), StandardCopyOption.REPLACE_EXISTING);

            assertThatThrownBy(() -> stockage.lire(clePiece)).isInstanceOf(DocumentIllisibleException.class);
            assertThatThrownBy(() -> kyc.lire(cleAudio)).isInstanceOf(DocumentIllisibleException.class);
        }
    }

    @Nested
    @DisplayName("configuration au démarrage")
    class Configuration {

        private final String cle = Base64.getEncoder().encodeToString(ChiffrementDocumentTest.cleAleatoire());

        @Test
        @DisplayName("sans KARTIER_AUDIO_REPERTOIRE : sous-répertoire « messages-vocaux » du répertoire des pièces d'identité")
        void repertoireParDefaut() throws IOException {
            Path kyc = racine.resolve("kyc");

            var configure = new StockageMessageVocalFichierLocal("", kyc.toString(), cle);
            String enregistree = transaction.execute(statut -> configure.enregistrer(MessagesVocaux.oggOpus(Duration.ofSeconds(1))));

            assertThat(Files.exists(kyc.resolve("messages-vocaux").resolve(enregistree))).isTrue();
        }

        @Test
        @DisplayName("KARTIER_AUDIO_REPERTOIRE absolu : utilisé tel quel")
        void repertoireConfigure() {
            Path audio = racine.resolve("ailleurs").resolve("audio");

            var configure = new StockageMessageVocalFichierLocal(audio.toString(), racine.resolve("kyc").toString(), cle);
            String enregistree = transaction.execute(statut -> configure.enregistrer(MessagesVocaux.oggOpus(Duration.ofSeconds(1))));

            assertThat(Files.exists(audio.resolve(enregistree))).isTrue();
            assertThat(Files.exists(racine.resolve("kyc"))).as("le répertoire des pièces n'est pas créé par le coffre audio").isFalse();
        }

        @Test
        @DisplayName("KARTIER_AUDIO_REPERTOIRE relatif : refus de démarrer")
        void repertoireRelatif() {
            assertThatThrownBy(() -> new StockageMessageVocalFichierLocal("audio", racine.toString(), cle))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("KARTIER_AUDIO_REPERTOIRE doit être un chemin absolu");
        }

        @ParameterizedTest(name = "« {0} »")
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("ni KARTIER_AUDIO_REPERTOIRE ni KARTIER_KYC_REPERTOIRE : refus de démarrer, en nommant les variables")
        void aucunRepertoire(String valeur) {
            assertThatThrownBy(() -> new StockageMessageVocalFichierLocal(valeur, valeur, cle))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("KARTIER_KYC_REPERTOIRE")
                .hasMessageContaining("KARTIER_AUDIO_REPERTOIRE");
        }

        @Test
        @DisplayName("clé maîtresse absente ou invalide : refus de démarrer")
        void cleInvalide() {
            assertThatThrownBy(() -> new StockageMessageVocalFichierLocal("", racine.toString(), ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("KARTIER_KYC_CLE_CHIFFREMENT");
        }

        @Test
        @DisplayName("la clé lue de la configuration est bien la clé dérivée de la clé maîtresse")
        void cleDeLaConfiguration() {
            byte[] maitresse = ChiffrementDocumentTest.cleAleatoire();
            var configure = new StockageMessageVocalFichierLocal(repertoire.toString(), "", Base64.getEncoder().encodeToString(maitresse));
            String enregistree = transaction.execute(statut -> configure.enregistrer("x".getBytes(StandardCharsets.US_ASCII)));

            var relu = new StockageMessageVocalFichierLocal(repertoire,
                new ChiffrementDocument(StockageMessageVocalFichierLocal.cleDerivee(maitresse)));
            assertThat(relu.lire(enregistree)).isEqualTo("x".getBytes(StandardCharsets.US_ASCII));
        }
    }

    private List<Path> fichiers() throws IOException {
        if (!Files.exists(repertoire)) {
            return List.of();
        }
        try (Stream<Path> contenu = Files.list(repertoire)) {
            return contenu.toList();
        }
    }

    private static boolean contient(byte[] botte, byte[] aiguille) {
        for (int i = 0; i + aiguille.length <= botte.length; i++) {
            if (Arrays.equals(botte, i, i + aiguille.length, aiguille, 0, aiguille.length)) {
                return true;
            }
        }
        return false;
    }
}
