package com.kartier.infrastructure.stockage;

import com.kartier.application.fake.PiecesIdentite;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Stockage des pièces d'identité sur le système de fichiers local (#8), dans un répertoire temporaire propre à
 * chaque test. Ce qui est prouvé ici :
 * <ul>
 *   <li>le nom du fichier est une clé UUID aléatoire, attribuée par le stockage, et le contenu est chiffré ;</li>
 *   <li>une clé qui ne serait pas un UUID canonique est refusée avant tout accès disque (aucun parcours de chemin) ;</li>
 *   <li>les écritures suivent la transaction de l'appelant : un fichier écrit dans une transaction annulée est
 *       supprimé, une suppression n'a lieu qu'après validation ;</li>
 *   <li>une altération ou un échange de fichiers est détecté à la lecture.</li>
 * </ul>
 * Les transactions sont de vraies transactions Spring (synchronisation comprise), sans ressource derrière.
 */
class StockageDocumentFichierLocalTest {

    @TempDir
    Path racine;

    private Path repertoire;
    private ChiffrementDocument chiffrement;
    private StockageDocumentFichierLocal stockage;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        repertoire = racine.resolve("kyc");
        chiffrement = new ChiffrementDocument(ChiffrementDocumentTest.cleAleatoire());
        stockage = new StockageDocumentFichierLocal(repertoire, chiffrement);
        transaction = new TransactionTemplate(new TransactionsSansRessource());
    }

    @Nested
    @DisplayName("enregistrer")
    class Enregistrer {

        @Test
        @DisplayName("transaction validée : un fichier nommé par une clé UUID aléatoire, contenu chiffré, relu à l'identique")
        void enregistreEtRelit() throws IOException {
            byte[] contenu = PiecesIdentite.png();

            String cle = dansUneTransactionValidee(() -> stockage.enregistrer(contenu));

            assertThat(UUID.fromString(cle).toString()).as("UUID canonique").isEqualTo(cle);
            assertThat(UUID.fromString(cle).version()).as("UUID aléatoire (version 4)").isEqualTo(4);
            assertThat(fichiers()).containsExactly(repertoire.resolve(cle));
            byte[] surDisque = Files.readAllBytes(repertoire.resolve(cle));
            assertThat(surDisque).isNotEqualTo(contenu);
            assertThat(contient(surDisque, Arrays.copyOf(contenu, 8))).as("signature PNG en clair sur le disque").isFalse();
            assertThat(chiffrement.dechiffrer(surDisque, cle.getBytes(StandardCharsets.US_ASCII))).isEqualTo(contenu);
            assertThat(stockage.lire(cle)).isEqualTo(contenu);
        }

        @Test
        @DisplayName("le même contenu deux fois : deux clés et deux fichiers distincts (la clé ne dérive pas du contenu)")
        void clesIndependantesDuContenu() throws IOException {
            byte[] contenu = PiecesIdentite.jpeg();

            String premiere = dansUneTransactionValidee(() -> stockage.enregistrer(contenu));
            String seconde = dansUneTransactionValidee(() -> stockage.enregistrer(contenu));

            assertThat(premiere).isNotEqualTo(seconde);
            assertThat(fichiers()).containsExactlyInAnyOrder(repertoire.resolve(premiere), repertoire.resolve(seconde));
        }

        @Test
        @DisplayName("transaction annulée : le fichier écrit est supprimé, rien ne reste")
        void transactionAnnulee() throws IOException {
            String[] cle = new String[1];

            transaction.executeWithoutResult(statut -> {
                cle[0] = stockage.enregistrer(PiecesIdentite.pdf());
                assertThat(Files.exists(repertoire.resolve(cle[0]))).as("écrit pendant la transaction").isTrue();
                statut.setRollbackOnly();
            });

            assertThat(fichiers()).isEmpty();
        }

        @Test
        @DisplayName("transaction interrompue par une exception : le fichier écrit est supprimé")
        void transactionEnEchec() throws IOException {
            assertThatThrownBy(() -> transaction.executeWithoutResult(statut -> {
                stockage.enregistrer(PiecesIdentite.pdf());
                throw new IllegalStateException("échec de l'enregistrement du dossier");
            })).isInstanceOf(IllegalStateException.class);

            assertThat(fichiers()).isEmpty();
        }

        @Test
        @DisplayName("hors transaction : refusé, rien n'est écrit (personne ne pourrait annuler le fichier)")
        void horsTransaction() throws IOException {
            assertThatThrownBy(() -> stockage.enregistrer(PiecesIdentite.png()))
                .isInstanceOf(IllegalStateException.class);
            assertThat(fichiers()).isEmpty();
        }

        @Test
        @DisplayName("sur POSIX : fichier lisible et modifiable par le seul compte de l'application (rw-------)")
        void droitsDuFichier() throws IOException {
            assumeTrue(posix(), "système de fichiers sans droits POSIX");

            String cle = dansUneTransactionValidee(() -> stockage.enregistrer(PiecesIdentite.png()));

            assertThat(Files.getPosixFilePermissions(repertoire.resolve(cle)))
                .isEqualTo(PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Nested
    @DisplayName("supprimer")
    class Supprimer {

        @Test
        @DisplayName("transaction validée : le fichier existe encore pendant la transaction, et disparaît à la validation")
        void suppressionApresValidation() throws IOException {
            String cle = dansUneTransactionValidee(() -> stockage.enregistrer(PiecesIdentite.png()));

            transaction.executeWithoutResult(statut -> {
                stockage.supprimer(cle);
                assertThat(Files.exists(repertoire.resolve(cle))).as("toujours présent avant validation").isTrue();
            });

            assertThat(fichiers()).isEmpty();
        }

        @Test
        @DisplayName("transaction annulée : le fichier est conservé (le dossier y renvoie toujours)")
        void suppressionAnnulee() throws IOException {
            String cle = dansUneTransactionValidee(() -> stockage.enregistrer(PiecesIdentite.png()));

            transaction.executeWithoutResult(statut -> {
                stockage.supprimer(cle);
                statut.setRollbackOnly();
            });

            assertThat(fichiers()).containsExactly(repertoire.resolve(cle));
            assertThat(stockage.lire(cle)).isEqualTo(PiecesIdentite.png());
        }

        @Test
        @DisplayName("fichier déjà absent : la validation n'échoue pas")
        void fichierDejaAbsent() {
            String cle = UUID.randomUUID().toString();

            transaction.executeWithoutResult(statut -> stockage.supprimer(cle));
        }

        @Test
        @DisplayName("hors transaction : refusé, le fichier est conservé")
        void horsTransaction() throws IOException {
            String cle = dansUneTransactionValidee(() -> stockage.enregistrer(PiecesIdentite.png()));

            assertThatThrownBy(() -> stockage.supprimer(cle)).isInstanceOf(IllegalStateException.class);
            assertThat(fichiers()).containsExactly(repertoire.resolve(cle));
        }
    }

    @Nested
    @DisplayName("lire")
    class Lire {

        @Test
        @DisplayName("clé inconnue : document illisible")
        void cleInconnue() {
            assertThatThrownBy(() -> stockage.lire(UUID.randomUUID().toString()))
                .isInstanceOf(DocumentIllisibleException.class);
        }

        @Test
        @DisplayName("un octet du fichier altéré sur le disque : document illisible")
        void fichierAltere() throws IOException {
            String cle = dansUneTransactionValidee(() -> stockage.enregistrer(PiecesIdentite.png()));
            Path fichier = repertoire.resolve(cle);
            byte[] octets = Files.readAllBytes(fichier);
            octets[octets.length / 2] ^= 0x01;
            Files.write(fichier, octets);

            assertThatThrownBy(() -> stockage.lire(cle)).isInstanceOf(DocumentIllisibleException.class);
        }

        @Test
        @DisplayName("fichier d'un prestataire recopié sous la clé d'un autre : document illisible")
        void fichiersEchanges() throws IOException {
            String cleA = dansUneTransactionValidee(() -> stockage.enregistrer(PiecesIdentite.png()));
            String cleB = dansUneTransactionValidee(() -> stockage.enregistrer(PiecesIdentite.pdf()));
            Files.copy(repertoire.resolve(cleA), repertoire.resolve(cleB), java.nio.file.StandardCopyOption.REPLACE_EXISTING);

            assertThatThrownBy(() -> stockage.lire(cleB)).isInstanceOf(DocumentIllisibleException.class);
        }

        @Test
        @DisplayName("même répertoire relu avec une autre clé de chiffrement : document illisible")
        void autreCleDeChiffrement() {
            String cle = dansUneTransactionValidee(() -> stockage.enregistrer(PiecesIdentite.png()));
            var autre = new StockageDocumentFichierLocal(repertoire, new ChiffrementDocument(ChiffrementDocumentTest.cleAleatoire()));

            assertThatThrownBy(() -> autre.lire(cle)).isInstanceOf(DocumentIllisibleException.class);
        }
    }

    @Nested
    @DisplayName("clés refusées : aucun parcours de chemin")
    class ClesRefusees {

        @ParameterizedTest(name = "« {0} »")
        @NullAndEmptySource
        @ValueSource(strings = {
            "../secret", "..\\secret", "../kyc-voisin/3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f", "/etc/passwd", "C:\\Windows\\win.ini",
            "3F1C2B8E-6D4A-4C1E-9B7F-0A1B2C3D4E5F", "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f/../../secret",
            "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f.jpg", "cni.jpg", "1-1-1-1-1", " 3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f"})
        @DisplayName("tout ce qui n'est pas un UUID canonique est refusé, en lecture comme en suppression")
        void cleNonCanonique(String cle) {
            assertThatThrownBy(() -> stockage.lire(cle)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> transaction.executeWithoutResult(statut -> stockage.supprimer(cle)))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("un fichier voisin du répertoire n'est ni lu ni supprimé par « ../ »")
        void fichierVoisinIntact() throws IOException {
            Path voisin = Files.writeString(racine.resolve("secret"), "ne pas toucher");

            assertThatThrownBy(() -> stockage.lire("../secret")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> transaction.executeWithoutResult(statut -> stockage.supprimer("../secret")))
                .isInstanceOf(IllegalArgumentException.class);

            assertThat(Files.readString(voisin)).isEqualTo("ne pas toucher");
        }
    }

    @Nested
    @DisplayName("configuration au démarrage")
    class Configuration {

        @Test
        @DisplayName("répertoire absent : créé (sous-dossiers compris), et utilisable aussitôt")
        void repertoireCree() {
            Path profond = racine.resolve("a").resolve("b").resolve("kyc");

            var cree = new StockageDocumentFichierLocal(profond, chiffrement);

            assertThat(Files.isDirectory(profond)).isTrue();
            String cle = dansUneTransactionValidee(() -> cree.enregistrer(PiecesIdentite.png()));
            assertThat(cree.lire(cle)).isEqualTo(PiecesIdentite.png());
        }

        @Test
        @DisplayName("sur POSIX : répertoire créé accessible au seul compte de l'application (rwx------)")
        void droitsDuRepertoire() throws IOException {
            assumeTrue(posix(), "système de fichiers sans droits POSIX");

            assertThat(Files.getPosixFilePermissions(repertoire)).isEqualTo(Set.of(
                PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        }

        @Test
        @DisplayName("aucun fichier de contrôle ne reste dans le répertoire après le démarrage")
        void pasDeResidu() throws IOException {
            assertThat(fichiers()).isEmpty();
        }

        @ParameterizedTest(name = "« {0} »")
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("KARTIER_KYC_REPERTOIRE absent : refus de démarrer, en nommant la variable")
        void repertoireNonConfigure(String valeur) {
            String cle = Base64.getEncoder().encodeToString(ChiffrementDocumentTest.cleAleatoire());

            assertThatThrownBy(() -> new StockageDocumentFichierLocal(valeur, cle))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("KARTIER_KYC_REPERTOIRE manquant");
        }

        @Test
        @DisplayName("chemin relatif : refusé (il dépendrait du dossier de lancement, peut-être servi ou versionné)")
        void cheminRelatif() {
            String cle = Base64.getEncoder().encodeToString(ChiffrementDocumentTest.cleAleatoire());

            assertThatThrownBy(() -> new StockageDocumentFichierLocal("kyc-documents", cle))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("chemin absolu");
        }

        @Test
        @DisplayName("le chemin désigne un fichier : refus de démarrer")
        void cheminEstUnFichier() throws IOException {
            Path fichier = Files.writeString(racine.resolve("pas-un-dossier"), "x");
            String cle = Base64.getEncoder().encodeToString(ChiffrementDocumentTest.cleAleatoire());

            assertThatThrownBy(() -> new StockageDocumentFichierLocal(fichier.toString(), cle))
                .isInstanceOf(IllegalStateException.class);
        }

        @Test
        @DisplayName("clé de chiffrement invalide : refus de démarrer")
        void cleInvalide() {
            assertThatThrownBy(() -> new StockageDocumentFichierLocal(repertoire.toString(), ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("KARTIER_KYC_CLE_CHIFFREMENT");
        }

        @Test
        @DisplayName("configuration valide : répertoire et clé tirés des variables")
        void configurationValide() {
            byte[] octets = ChiffrementDocumentTest.cleAleatoire();
            var configure = new StockageDocumentFichierLocal(repertoire.toString(), Base64.getEncoder().encodeToString(octets));
            String cle = dansUneTransactionValidee(() -> configure.enregistrer(PiecesIdentite.png()));

            assertThat(new StockageDocumentFichierLocal(repertoire, new ChiffrementDocument(octets)).lire(cle))
                .isEqualTo(PiecesIdentite.png());
        }
    }

    private String dansUneTransactionValidee(java.util.function.Supplier<String> action) {
        return transaction.execute(statut -> action.get());
    }

    private List<Path> fichiers() throws IOException {
        if (!Files.exists(repertoire)) {
            return List.of();
        }
        try (Stream<Path> contenu = Files.list(repertoire)) {
            return contenu.toList();
        }
    }

    private static boolean posix() {
        return FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    }

    private static boolean contient(byte[] botte, byte[] aiguille) {
        for (int i = 0; i + aiguille.length <= botte.length; i++) {
            if (Arrays.equals(botte, i, i + aiguille.length, aiguille, 0, aiguille.length)) {
                return true;
            }
        }
        return false;
    }

    /** Gestionnaire de transactions sans ressource : seule la synchronisation (validation, annulation) est réelle. */
    static final class TransactionsSansRessource extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
