package com.kartier.infrastructure.stockage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** HKDF-SHA256 (RFC 5869), vérifiée sur les vecteurs de test de la RFC elle-même (annexe A). */
class DerivationCleTest {

    private static final HexFormat HEX = HexFormat.of();

    @Test
    @DisplayName("RFC 5869, cas A.1 : sel et contexte fournis, 42 octets")
    void casA1() {
        byte[] cle = HEX.parseHex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b");
        byte[] sel = HEX.parseHex("000102030405060708090a0b0c");
        byte[] info = HEX.parseHex("f0f1f2f3f4f5f6f7f8f9");

        assertThat(HEX.formatHex(DerivationCle.hkdfSha256(cle, sel, info, 42)))
            .isEqualTo("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865");
    }

    @Test
    @DisplayName("RFC 5869, cas A.3 : sans sel ni contexte (sel nul de 32 octets), 42 octets")
    void casA3() {
        byte[] cle = HEX.parseHex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b");

        assertThat(HEX.formatHex(DerivationCle.hkdfSha256(cle, new byte[0], new byte[0], 42)))
            .isEqualTo("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8");
    }

    @Test
    @DisplayName("deux contextes différents : deux clés sans rapport ; même contexte : même clé")
    void separationParContexte() {
        byte[] maitresse = ChiffrementDocumentTest.cleAleatoire();

        byte[] audio = DerivationCle.hkdfSha256(maitresse, null, "a".getBytes(), 32);
        byte[] autre = DerivationCle.hkdfSha256(maitresse, null, "b".getBytes(), 32);

        assertThat(audio).hasSize(32).isNotEqualTo(autre).isNotEqualTo(maitresse);
        assertThat(DerivationCle.hkdfSha256(maitresse, null, "a".getBytes(), 32)).isEqualTo(audio);
    }

    @Test
    @DisplayName("longueur hors de 1 à 255 × 32 octets : refusée")
    void longueurInvalide() {
        byte[] maitresse = ChiffrementDocumentTest.cleAleatoire();

        assertThatThrownBy(() -> DerivationCle.hkdfSha256(maitresse, null, new byte[0], 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DerivationCle.hkdfSha256(maitresse, null, new byte[0], 255 * 32 + 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
