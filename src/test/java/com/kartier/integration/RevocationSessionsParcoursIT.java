package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Révocation de l'accès des comptes désactivés (#29), sur l'application complète : vrais jetons émis par la connexion,
 * filtre de sécurité, vérification de session relue dans PostgreSQL migré par Flyway (V25). Avant #29, un jeton émis avant
 * la désactivation restait accepté partout pendant 24 h, sauf sur les deux créations protégées depuis #24.
 *
 * <p>Plusieurs familles d'endpoints sont sondées avec le même jeton : profil, demandes (lecture et écriture), notifications,
 * conversations, recherche de services. Chaque réponse d'erreur suit le contrat de l'API (ADR 0009).
 */
@SpringBootTest
@AutoConfigureMockMvc
class RevocationSessionsParcoursIT extends AvecPostgresReel {

    private static final String SECRET;

    static {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        SECRET = Base64.getEncoder().encodeToString(secret);
    }

    private static final String MOT_DE_PASSE = "Mot-de-passe-29";

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        proprietes.add("kartier.jwt.secret", () -> SECRET);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private ObjectMapper json;

    private String jetonAdmin;
    private UUID admin;

    @BeforeEach
    void administrateur() {
        admin = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, 'ADMIN')",
            admin, "Administrateur 29", admin + "@example.test", "!aucune-connexion");
        jetonAdmin = jetons.generateToken(User.builder().id(admin).email(admin + "@example.test").role(UserRole.ADMIN).build());
    }

    @Test
    @DisplayName("désactivation : le jeton déjà émis est refusé partout (403 COMPTE_DESACTIVE), la connexion aussi ; "
        + "réactivation : l'ancien jeton reste refusé (401 SESSION_REVOQUEE), un nouveau jeton fonctionne")
    void parcoursCompletDuJeton() throws Exception {
        Compte awa = inscrire("CLIENT");
        Compte yao = inscrire("PRESTATAIRE");
        sondes(awa.jeton()).forEach(sonde -> statut(sonde, 200, 201));
        long demandesAvant = demandesDe(awa.id());

        statut(basculer(awa.id()), 200);
        assertThat(etat(awa.id())).isEqualTo("false/1");

        for (RequestBuilder sonde : sondes(awa.jeton())) {
            assertThat(erreur(sonde, 403, "COMPTE_DESACTIVE").get("message").asText()).isEqualTo("Compte désactivé");
        }
        erreur(avecJeton(put("/api/v1/users/me"), awa.jeton()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"nom\": \"Awa modifiée\"}"), 403, "COMPTE_DESACTIVE");
        assertThat(demandesDe(awa.id())).as("aucune demande créée avec le jeton refusé").isEqualTo(demandesAvant);
        assertThat(jdbc.queryForObject("SELECT nom FROM users WHERE id = ?", String.class, awa.id())).isEqualTo("Client 29");

        // Connexion : refus explicite avec le bon mot de passe ; rien n'est appris sans lui.
        erreur(connexion(awa.email(), MOT_DE_PASSE, null), 403, "COMPTE_DESACTIVE");
        erreur(connexion(awa.email(), "mauvais-mot-de-passe", null), 401, "IDENTIFIANTS_INVALIDES");
        // Un endpoint public reste accessible avec le jeton refusé dans l'en-tête (les clients le joignent toujours).
        statut(connexion(yao.email(), MOT_DE_PASSE, awa.jeton()), 200);

        statut(basculer(awa.id()), 200);
        assertThat(etat(awa.id())).isEqualTo("true/2");

        for (RequestBuilder sonde : sondes(awa.jeton())) {
            MvcResult revoque = mvc.perform(sonde).andReturn();
            assertThat(revoque.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Bearer error=\"invalid_token\"");
            erreur(sonde, 401, "SESSION_REVOQUEE");
        }

        String nouveauJeton = json.readTree(contenu(connexion(awa.email(), MOT_DE_PASSE, awa.jeton()), 200)).get("token").asText();
        sondes(nouveauJeton).forEach(sonde -> statut(sonde, 200, 201));
        assertThat(demandesDe(awa.id())).isEqualTo(demandesAvant + 1);
    }

    @Test
    @DisplayName("la base fait foi à chaque requête : activation, rôle et version des jetons relus, quel que soit le chemin")
    void laBaseFaitFoi() throws Exception {
        Compte awa = inscrire("CLIENT");
        RequestBuilder profil = avecJeton(get("/api/v1/users/me"), awa.jeton());

        // Désactivation hors application (SQL) : refusée dès la requête suivante, sans attendre l'expiration du jeton.
        jdbc.update("UPDATE users SET actif = FALSE WHERE id = ?", awa.id());
        erreur(profil, 403, "COMPTE_DESACTIVE");
        jdbc.update("UPDATE users SET actif = TRUE WHERE id = ?", awa.id());
        statut(profil, 200);

        jdbc.update("UPDATE users SET role = 'PRESTATAIRE' WHERE id = ?", awa.id());
        erreur(profil, 401, "SESSION_REVOQUEE");
        jdbc.update("UPDATE users SET role = 'CLIENT' WHERE id = ?", awa.id());
        statut(profil, 200);

        jdbc.update("UPDATE users SET version_jetons = version_jetons + 1 WHERE id = ?", awa.id());
        erreur(profil, 401, "SESSION_REVOQUEE");
    }

    @Test
    @DisplayName("jeton authentique sans version (émis avant #29), d'un compte inconnu, ou au rôle forgé : 401 SESSION_REVOQUEE")
    void jetonsQuiNeDecriventAucunCompte() throws Exception {
        Compte awa = inscrire("CLIENT");

        String sansVersion = signer(b -> b.subject(awa.id().toString()).claim("role", "CLIENT"));
        String roleForge = signer(b -> b.subject(awa.id().toString()).claim("role", "ADMIN").claim("ver", 0));
        String inconnu = jetons.generateToken(User.builder().id(UUID.randomUUID()).email("x@example.test")
            .role(UserRole.CLIENT).build());

        for (String jeton : List.of(sansVersion, roleForge, inconnu)) {
            erreur(avecJeton(get("/api/v1/users/me"), jeton), 401, "SESSION_REVOQUEE");
            erreur(avecJeton(get("/api/v1/admin/users"), jeton), 401, "SESSION_REVOQUEE");
        }
        statut(avecJeton(get("/api/v1/users/me"), awa.jeton()), 200);
    }

    @Test
    @DisplayName("administrateur : non désactivable (403 ACCES_REFUSE), sa version des jetons et son jeton restent valides")
    void administrateurNonDesactivable() throws Exception {
        erreur(avecJeton(put("/api/v1/admin/users/{id}/toggle-actif", admin), jetonAdmin), 403, "ACCES_REFUSE");

        assertThat(etat(admin)).isEqualTo("true/0");
        statut(avecJeton(get("/api/v1/admin/users"), jetonAdmin), 200);
    }

    @Test
    @DisplayName("sans jeton, ou jeton illisible : réponse inchangée (403 sans corps, #90)")
    void sansJetonInchange() throws Exception {
        assertThat(contenu(get("/api/v1/users/me"), 403)).isEmpty();
        assertThat(contenu(avecJeton(get("/api/v1/users/me"), "jeton-invalide"), 403)).isEmpty();
    }

    // ---- Sondes : une requête par famille d'endpoints, toutes autorisées au client tant que son compte est actif ----

    private List<RequestBuilder> sondes(String jeton) {
        return List.of(
            avecJeton(get("/api/v1/users/me"), jeton),
            avecJeton(get("/api/v1/demandes/mes-demandes"), jeton),
            avecJeton(post("/api/v1/demandes"), jeton).contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorie\": \"PLOMBERIE\", \"titre\": \"Fuite sous l'évier\"}"),
            avecJeton(get("/api/v1/notifications"), jeton),
            avecJeton(get("/api/v1/chat/conversations"), jeton),
            avecJeton(get("/api/v1/services/search").param("lat", "5.35").param("lon", "-4.0").param("rayon", "5"), jeton));
    }

    // ---- HTTP ----

    private Compte inscrire(String role) throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String nom = "CLIENT".equals(role) ? "Client 29" : "Prestataire 29";
        JsonNode reponse = json.readTree(contenu(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content("{\"nom\": \"%s\", \"email\": \"%s\", \"password\": \"%s\", \"role\": \"%s\"}"
                .formatted(nom, email, MOT_DE_PASSE, role)), 201));
        return new Compte(UUID.fromString(reponse.get("userId").asText()), email, reponse.get("token").asText());
    }

    private MockHttpServletRequestBuilder connexion(String email, String motDePasse, String jetonJoint) {
        MockHttpServletRequestBuilder requete = post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, motDePasse));
        return jetonJoint == null ? requete : avecJeton(requete, jetonJoint);
    }

    private RequestBuilder basculer(UUID compte) {
        return avecJeton(put("/api/v1/admin/users/{id}/toggle-actif", compte), jetonAdmin);
    }

    private static MockHttpServletRequestBuilder avecJeton(MockHttpServletRequestBuilder requete, String jeton) {
        return requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton);
    }

    private void statut(RequestBuilder requete, Integer... acceptes) {
        try {
            assertThat(mvc.perform(requete).andReturn().getResponse().getStatus()).isIn((Object[]) acceptes);
        } catch (Exception echec) {
            throw new IllegalStateException(echec);
        }
    }

    private String contenu(RequestBuilder requete, int statut) throws Exception {
        MvcResult resultat = mvc.perform(requete).andReturn();
        assertThat(resultat.getResponse().getStatus()).isEqualTo(statut);
        return resultat.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** Erreur au format de l'API (ADR 0009) : statut, code, identifiant de corrélation du corps = celui de l'en-tête. */
    private JsonNode erreur(RequestBuilder requete, int statut, String code) throws Exception {
        MvcResult resultat = mvc.perform(requete).andReturn();
        assertThat(resultat.getResponse().getStatus()).as("statut").isEqualTo(statut);
        JsonNode corps = json.readTree(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(corps.get("code").asText()).as("code").isEqualTo(code);
        assertThat(corps.get("status").asInt()).isEqualTo(statut);
        assertThat(corps.get("correlationId").asText()).isEqualTo(resultat.getResponse().getHeader("X-Correlation-Id"));
        return corps;
    }

    // ---- Base et jetons ----

    private String etat(UUID compte) {
        return jdbc.queryForObject("SELECT actif || '/' || version_jetons FROM users WHERE id = ?", String.class, compte);
    }

    private long demandesDe(UUID client) {
        return jdbc.queryForObject("SELECT count(*) FROM demandes WHERE client_id = ?", Long.class, client);
    }

    /** Un jeton signé avec la clé de l'application, aux revendications choisies, valable une heure. */
    private static String signer(Function<io.jsonwebtoken.JwtBuilder, io.jsonwebtoken.JwtBuilder> revendications) {
        return revendications.apply(Jwts.builder())
            .expiration(new Date(System.currentTimeMillis() + 3_600_000L))
            .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
            .compact();
    }

    private record Compte(UUID id, String email, String jeton) {
    }
}
