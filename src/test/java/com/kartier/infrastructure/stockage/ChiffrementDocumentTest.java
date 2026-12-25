package com.kartier.infrastructure.stockage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chiffrement au repos des pièces d'identité (#8) : AES-256-GCM, vecteur d'initialisation aléatoire à chaque
 * écriture, et la clé de stockage du document comme donnée associée (un fichier déplacé sous un autre nom ne se
 * déchiffre plus).
 */
class ChiffrementDocumentTest {

    private static final byte[] CONTENU = "%PDF-1.7 pièce d'identité de test".getBytes(StandardCharsets.UTF_8);
    private static final byte[] DOCUMENT_A = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] DOCUMENT_B = "7e6d5c4b-3a29-4817-8f6e-5d4c3b2a1908".getBytes(StandardCharsets.US_ASCII);

    private final ChiffrementDocument chiffrement = new ChiffrementDocument(cleAleatoire());

    @Test
    @DisplayName("aller-retour : le déchiffré est identique au clair")
    void allerRetour() {
        assertThat(chiffrement.dechiffrer(chiffrement.chiffrer(CONTENU, DOCUMENT_A), DOCUMENT_A)).isEqualTo(CONTENU);
    }

    @Test
    @DisplayName("le chiffré ne contient pas le clair, et pèse le clair + 29 octets (version, IV de 12, étiquette de 16)")
    void chiffreOpaque() {
        byte[] chiffre = chiffrement.chiffrer(CONTENU, DOCUMENT_A);

        assertThat(chiffre).hasSize(CONTENU.length + 1 + 12 + 16);
        assertThat(contient(chiffre, "%PDF".getBytes(StandardCharsets.US_ASCII))).isFalse();
        assertThat(chiffre[0]).as("octet de version du format").isEqualTo((byte) 1);
    }

    @Test
    @DisplayName("deux chiffrements du même contenu diffèrent (IV aléatoire)")
    void ivAleatoire() {
        assertThat(chiffrement.chiffrer(CONTENU, DOCUMENT_A)).isNotEqualTo(chiffrement.chiffrer(CONTENU, DOCUMENT_A));
    }

    @Test
    @DisplayName("un contenu vide se chiffre et se déchiffre aussi")
    void contenuVide() {
        assertThat(chiffrement.dechiffrer(chiffrement.chiffrer(new byte[0], DOCUMENT_A), DOCUMENT_A)).isEmpty();
    }

    @Test
    @DisplayName("document lu sous une autre clé de stockage (fichier déplacé ou échangé) : refusé")
    void autreDonneeAssociee() {
        byte[] chiffre = chiffrement.chiffrer(CONTENU, DOCUMENT_A);

        assertThatThrownBy(() -> chiffrement.dechiffrer(chiffre, DOCUMENT_B))
            .isInstanceOf(DocumentIllisibleException.class);
    }

    @Test
    @DisplayName("un seul octet altéré, n'importe où : refusé (intégrité)")
    void octetAltere() {
        byte[] chiffre = chiffrement.chiffrer(CONTENU, DOCUMENT_A);
        for (int position : new int[]{1, 13, chiffre.length / 2, chiffre.length - 1}) {
            byte[] altere = chiffre.clone();
            altere[position] ^= 0x01;

            assertThatThrownBy(() -> chiffrement.dechiffrer(altere, DOCUMENT_A))
                .as("octet %d altéré", position)
                .isInstanceOf(DocumentIllisibleException.class);
        }
    }

    @Test
    @DisplayName("autre clé de chiffrement : refusé")
    void autreCle() {
        byte[] chiffre = chiffrement.chiffrer(CONTENU, DOCUMENT_A);

        assertThatThrownBy(() -> new ChiffrementDocument(cleAleatoire()).dechiffrer(chiffre, DOCUMENT_A))
            .isInstanceOf(DocumentIllisibleException.class);
    }

    @Test
    @DisplayName("fichier tronqué ou de version inconnue : refusé")
    void formatInvalide() {
        byte[] chiffre = chiffrement.chiffrer(CONTENU, DOCUMENT_A);
        byte[] autreVersion = chiffre.clone();
        autreVersion[0] = 2;

        assertThatThrownBy(() -> chiffrement.dechiffrer(Arrays.copyOf(chiffre, 20), DOCUMENT_A))
            .isInstanceOf(DocumentIllisibleException.class);
        assertThatThrownBy(() -> chiffrement.dechiffrer(new byte[0], DOCUMENT_A))
            .isInstanceOf(DocumentIllisibleException.class);
        assertThatThrownBy(() -> chiffrement.dechiffrer(autreVersion, DOCUMENT_A))
            .isInstanceOf(DocumentIllisibleException.class)
            .hasMessageContaining("version");
    }

    @Test
    @DisplayName("une clé qui n'a pas exactement 256 bits est refusée à la construction")
    void cleDeMauvaiseTaille() {
        assertThatThrownBy(() -> new ChiffrementDocument(new byte[16])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChiffrementDocument(new byte[33])).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("la clé fournie est copiée : la modifier ensuite ne change pas le chiffrement")
    void cleCopiee() {
        byte[] cle = cleAleatoire();
        ChiffrementDocument avecCopie = new ChiffrementDocument(cle);
        byte[] chiffre = avecCopie.chiffrer(CONTENU, DOCUMENT_A);

        Arrays.fill(cle, (byte) 0);

        assertThat(avecCopie.dechiffrer(chiffre, DOCUMENT_A)).isEqualTo(CONTENU);
    }

    static byte[] cleAleatoire() {
        byte[] cle = new byte[32];
        new SecureRandom().nextBytes(cle);
        return cle;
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
