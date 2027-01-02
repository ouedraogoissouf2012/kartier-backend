package com.kartier.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Politique de mot de passe (#35) : une seule source de vérité pour l'inscription et l'amorçage administrateur.
 * La borne haute se compte en OCTETS UTF-8, parce que BCrypt ignore silencieusement tout ce qui dépasse 72 octets :
 * un mot de passe plus long verrait sa fin non vérifiée.
 */
class PolitiqueMotDePasseTest {

    private static String caracteres(int combien) {
        return "a".repeat(combien);
    }

    @Nested
    @DisplayName("longueur minimale")
    class LongueurMinimale {

        @Test
        @DisplayName("12 caractères sont exigés")
        void minimum() {
            assertThat(PolitiqueMotDePasse.LONGUEUR_MINIMALE).isEqualTo(12);
        }

        @ParameterizedTest
        @ValueSource(ints = {1, 5, 6, 11})
        @DisplayName("refuse un mot de passe trop court, dont les 6 caractères d'avant #35")
        void refuseTropCourt(int longueur) {
            assertThat(PolitiqueMotDePasse.conforme(caracteres(longueur))).isFalse();
            assertThatThrownBy(() -> PolitiqueMotDePasse.exiger(caracteres(longueur)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("12");
        }

        @Test
        @DisplayName("accepte exactement 12 caractères")
        void accepteLeMinimum() {
            assertThat(PolitiqueMotDePasse.conforme(caracteres(12))).isTrue();
            assertThatCode(() -> PolitiqueMotDePasse.exiger(caracteres(12))).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("borne haute en octets (BCrypt)")
    class BorneHaute {

        @Test
        @DisplayName("72 octets au plus")
        void maximum() {
            assertThat(PolitiqueMotDePasse.OCTETS_MAXIMUM).isEqualTo(72);
        }

        @Test
        @DisplayName("accepte exactement 72 octets")
        void accepteLaBorne() {
            String mot = caracteres(72);
            assertThat(mot.getBytes(StandardCharsets.UTF_8)).hasSize(72);
            assertThat(PolitiqueMotDePasse.conforme(mot)).isTrue();
        }

        @Test
        @DisplayName("refuse 73 octets")
        void refuseAuDela() {
            assertThat(PolitiqueMotDePasse.conforme(caracteres(73))).isFalse();
            assertThatThrownBy(() -> PolitiqueMotDePasse.exiger(caracteres(73)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("72");
        }

        @Test
        @DisplayName("compte des OCTETS, pas des caractères : 24 emojis font 96 octets et sont refusés")
        void compteDesOctetsPasDesCaracteres() {
            String emojis = "🔐".repeat(24);
            assertThat(emojis.getBytes(StandardCharsets.UTF_8)).hasSize(96);
            assertThat(PolitiqueMotDePasse.conforme(emojis)).isFalse();
        }

        @Test
        @DisplayName("un mot de passe accentué court en caractères mais long en octets est refusé")
        void accentsComptesEnOctets() {
            String accents = "é".repeat(40);
            assertThat(accents).hasSize(40);
            assertThat(accents.getBytes(StandardCharsets.UTF_8)).hasSize(80);
            assertThat(PolitiqueMotDePasse.conforme(accents)).isFalse();
        }
    }

    @Nested
    @DisplayName("valeurs absentes")
    class Absentes {

        @Test
        @DisplayName("null et blanc sont refusés sans lever d'exception de pointeur")
        void nullEtBlanc() {
            assertThat(PolitiqueMotDePasse.conforme(null)).isFalse();
            assertThat(PolitiqueMotDePasse.conforme("            ")).isFalse();
            assertThatThrownBy(() -> PolitiqueMotDePasse.exiger(null))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("aucun message d'erreur ne contient la valeur reçue")
    void aucuneFuiteDeValeur() {
        String secretDeTest = "fabrique-pour-le-test-0000000000000000000000000000000000000000000000000000";
        assertThatThrownBy(() -> PolitiqueMotDePasse.exiger(secretDeTest))
            .hasMessageNotContaining(secretDeTest);
    }
}
