package com.kartier.infrastructure.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.security.SecureRandom;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Le secret JWT n'a plus de valeur par défaut et doit être sûr, sinon l'application ne démarre pas (#23). */
class CleJwtTest {

    /** Valeur publiée dans le dépôt jusqu'à #23 (« kartier-secret-key-change-in-production »). */
    private static final String SECRET_COMPROMIS = "a2FydGllci1zZWNyZXQta2V5LWNoYW5nZS1pbi1wcm9kdWN0aW9u";

    @Test
    @DisplayName("un secret base64 d'au moins 256 bits donne une clé HMAC")
    void secretValide() {
        assertThat(CleJwt.depuis(secretAleatoire(48))).isNotNull();
        assertThat(CleJwt.depuis(secretAleatoire(32)).getEncoded()).hasSize(32);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("secret absent : refus avec la marche à suivre")
    void secretAbsent(String secret) {
        assertThatThrownBy(() -> CleJwt.depuis(secret))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("JWT_SECRET")
            .hasMessageContaining("openssl rand -base64");
    }

    @Test
    @DisplayName("le secret publié dans le dépôt est refusé même s'il est fourni explicitement")
    void secretCompromisRefuse() {
        assertThatThrownBy(() -> CleJwt.depuis(SECRET_COMPROMIS))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("compromis");
        assertThatThrownBy(() -> CleJwt.depuis("  " + SECRET_COMPROMIS + "  "))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("compromis");
    }

    @Test
    @DisplayName("secret trop court (moins de 256 bits) : refus")
    void secretTropCourt() {
        assertThatThrownBy(() -> CleJwt.depuis(secretAleatoire(31)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("248 bits")
            .hasMessageContaining("256");
    }

    @Test
    @DisplayName("secret qui n'est pas du base64 : refus")
    void secretNonBase64() {
        assertThatThrownBy(() -> CleJwt.depuis("ceci n'est pas du base64 !!! ceci n'est pas du base64"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("base64");
    }

    @Test
    @DisplayName("aucun message d'erreur ne contient la valeur du secret")
    void messageSansLeSecret() {
        String court = secretAleatoire(16);

        assertThatThrownBy(() -> CleJwt.depuis(court)).message().doesNotContain(court);
        assertThatThrownBy(() -> CleJwt.depuis(SECRET_COMPROMIS)).message().doesNotContain(SECRET_COMPROMIS);
    }

    static String secretAleatoire(int octets) {
        byte[] valeur = new byte[octets];
        new SecureRandom().nextBytes(valeur);
        return Base64.getEncoder().encodeToString(valeur);
    }
}
