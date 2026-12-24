package com.kartier.infrastructure.security;

import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.model.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.kartier.infrastructure.security.CleJwtTest.secretAleatoire;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtAdapterTest {

    private static final long UNE_HEURE = 3_600_000L;

    @Test
    @DisplayName("un jeton émis est valide et porte l'identifiant et le rôle de l'utilisateur")
    void jetonEmisValide() {
        JwtAdapter adapter = new JwtAdapter(secretAleatoire(48), UNE_HEURE);
        User yao = Utilisateurs.prestataire(UUID.randomUUID());

        String jeton = adapter.generateToken(yao);

        assertThat(adapter.isTokenValid(jeton)).isTrue();
        assertThat(adapter.extractUserId(jeton)).isEqualTo(yao.getId().toString());
        assertThat(adapter.extractClaims(jeton).get("role", String.class)).isEqualTo("PRESTATAIRE");
    }

    @Test
    @DisplayName("un jeton signé avec une autre clé est refusé (un secret différent invalide les anciens jetons)")
    void autreCleRefusee() {
        JwtAdapter emetteur = new JwtAdapter(secretAleatoire(48), UNE_HEURE);
        JwtAdapter verificateur = new JwtAdapter(secretAleatoire(48), UNE_HEURE);

        String jeton = emetteur.generateToken(Utilisateurs.client(UUID.randomUUID()));

        assertThat(verificateur.isTokenValid(jeton)).isFalse();
    }

    @Test
    @DisplayName("un jeton expiré est refusé")
    void jetonExpire() {
        JwtAdapter adapter = new JwtAdapter(secretAleatoire(48), -1_000L);

        assertThat(adapter.isTokenValid(adapter.generateToken(Utilisateurs.client(UUID.randomUUID())))).isFalse();
    }

    @Test
    @DisplayName("sans secret, l'adapter ne se construit pas : l'application refuse de démarrer (#23)")
    void sansSecretPasDeDemarrage() {
        assertThatThrownBy(() -> new JwtAdapter("", UNE_HEURE))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("JWT_SECRET");
    }
}
