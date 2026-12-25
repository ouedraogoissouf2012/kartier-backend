package com.kartier.infrastructure.stockage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Clé de chiffrement des pièces d'identité, lue au démarrage depuis {@code KARTIER_KYC_CLE_CHIFFREMENT} (#8) :
 * 32 octets encodés en base64, sans valeur par défaut. Aucun message d'erreur ne contient la valeur.
 */
class CleChiffrementDocumentTest {

    @Test
    @DisplayName("32 octets en base64 : acceptée, espaces de bord ignorés")
    void cleValide() {
        byte[] octets = ChiffrementDocumentTest.cleAleatoire();

        assertThat(CleChiffrementDocument.depuis("  " + Base64.getEncoder().encodeToString(octets) + "\n")).isEqualTo(octets);
    }

    @ParameterizedTest(name = "« {0} »")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("absente : refus de démarrer, en nommant la variable et la commande pour la générer")
    void absente(String valeur) {
        assertThatThrownBy(() -> CleChiffrementDocument.depuis(valeur))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("KARTIER_KYC_CLE_CHIFFREMENT manquante")
            .hasMessageContaining("openssl rand -base64 32");
    }

    @Test
    @DisplayName("pas du base64 : refus de démarrer, sans recopier la valeur")
    void pasDuBase64() {
        String valeur = "ceci n'est pas du base64 !!";

        assertThatThrownBy(() -> CleChiffrementDocument.depuis(valeur))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("base64")
            .hasMessageNotContaining(valeur);
    }

    @ParameterizedTest(name = "{0} octets")
    @ValueSource(ints = {16, 24, 31, 33, 48})
    @DisplayName("autre longueur que 256 bits : refus de démarrer, sans recopier la valeur")
    void mauvaiseLongueur(int taille) {
        String valeur = Base64.getEncoder().encodeToString(new byte[taille]);

        assertThatThrownBy(() -> CleChiffrementDocument.depuis(valeur))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("256 bits")
            .hasMessageContaining(String.valueOf(taille * 8))
            .hasMessageNotContaining(valeur);
    }
}
