package com.kartier.infrastructure.security;

import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Date;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static com.kartier.infrastructure.security.CleJwtTest.secretAleatoire;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtAdapterTest {

    private static final long UNE_HEURE = 3_600_000L;

    private final String secret = secretAleatoire(48);
    private final JwtAdapter adapter = new JwtAdapter(secret, UNE_HEURE);

    @Test
    @DisplayName("un jeton émis se relit : titulaire, rôle et version des jetons du compte à l'émission (#29)")
    void jetonEmisRelu() {
        User yao = Utilisateurs.prestataire(UUID.randomUUID()).toBuilder().versionJetons(7).build();

        assertThat(adapter.lire(adapter.generateToken(yao)))
            .contains(new RevendicationsJeton(yao.getId(), UserRole.PRESTATAIRE, 7));
    }

    @Test
    @DisplayName("le nom du principal est l'identifiant du titulaire, comme avant #29")
    void nomDuPrincipal() {
        User awa = Utilisateurs.client(UUID.randomUUID());

        assertThat(adapter.lire(adapter.generateToken(awa))).get().extracting(RevendicationsJeton::getName)
            .isEqualTo(awa.getId().toString());
    }

    @Test
    @DisplayName("un jeton signé avec une autre clé n'est pas lu (un secret différent invalide les anciens jetons)")
    void autreCleRefusee() {
        JwtAdapter emetteur = new JwtAdapter(secretAleatoire(48), UNE_HEURE);

        assertThat(adapter.lire(emetteur.generateToken(Utilisateurs.client(UUID.randomUUID())))).isEmpty();
    }

    @Test
    @DisplayName("un jeton expiré n'est pas lu")
    void jetonExpire() {
        JwtAdapter expire = new JwtAdapter(secret, -1_000L);

        assertThat(adapter.lire(expire.generateToken(Utilisateurs.client(UUID.randomUUID())))).isEmpty();
    }

    @ParameterizedTest(name = "« {0} »")
    @ValueSource(strings = {"", "jeton-invalide", "a.b.c", "eyJhbGciOiJub25lIn0.eyJzdWIiOiJ4In0."})
    @DisplayName("un texte qui n'est pas un jeton signé n'est pas lu (y compris « alg: none »)")
    void illisible(String jeton) {
        assertThat(adapter.lire(jeton)).isEmpty();
    }

    @Test
    @DisplayName("jeton authentique sans expiration, ou dont le titulaire n'est pas un identifiant : non lu")
    void sansExpirationOuSansTitulaire() {
        UUID id = UUID.randomUUID();

        assertThat(adapter.lire(forger(b -> b.subject(id.toString()).claim("role", "CLIENT").claim("ver", 0)))).isEmpty();
        assertThat(adapter.lire(forger(b -> b.subject("admin").claim("role", "CLIENT").claim("ver", 0)
            .expiration(dansUneHeure())))).isEmpty();
        assertThat(adapter.lire(forger(b -> b.claim("role", "CLIENT").claim("ver", 0).expiration(dansUneHeure())))).isEmpty();
    }

    @Test
    @DisplayName("jeton émis avant #29 (sans version), version non entière ou rôle inconnu : lu, revendication à null")
    void revendicationsIllisibles() {
        UUID id = UUID.randomUUID();

        assertThat(adapter.lire(forger(b -> b.subject(id.toString()).claim("role", "CLIENT").expiration(dansUneHeure()))))
            .contains(new RevendicationsJeton(id, UserRole.CLIENT, null));
        assertThat(adapter.lire(forger(b -> b.subject(id.toString()).claim("role", "CLIENT").claim("ver", "3")
            .expiration(dansUneHeure()))))
            .contains(new RevendicationsJeton(id, UserRole.CLIENT, null));
        assertThat(adapter.lire(forger(b -> b.subject(id.toString()).claim("role", "CLIENT").claim("ver", 1.5)
            .expiration(dansUneHeure()))))
            .contains(new RevendicationsJeton(id, UserRole.CLIENT, null));
        assertThat(adapter.lire(forger(b -> b.subject(id.toString()).claim("role", "SUPERADMIN").claim("ver", 3)
            .expiration(dansUneHeure()))))
            .contains(new RevendicationsJeton(id, null, 3));
        assertThat(adapter.lire(forger(b -> b.subject(id.toString()).claim("ver", 3).expiration(dansUneHeure()))))
            .contains(new RevendicationsJeton(id, null, 3));
    }

    @Test
    @DisplayName("sans secret, l'adapter ne se construit pas : l'application refuse de démarrer (#23)")
    void sansSecretPasDeDemarrage() {
        assertThatThrownBy(() -> new JwtAdapter("", UNE_HEURE))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("JWT_SECRET");
    }

    /** Un jeton signé avec la clé de l'adapter, aux revendications choisies par le test. */
    private String forger(UnaryOperator<JwtBuilder> revendications) {
        return revendications.apply(Jwts.builder()).signWith(CleJwt.depuis(secret)).compact();
    }

    private static Date dansUneHeure() {
        return new Date(System.currentTimeMillis() + UNE_HEURE);
    }
}
