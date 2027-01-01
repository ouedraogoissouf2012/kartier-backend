package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Inscription et connexion (#30) sur l'application complète : validation du corps, use cases, BCrypt, PostgreSQL migré
 * par Flyway, vrais jetons JWT. Chaque jeton reçu est présenté à un endpoint réservé à son rôle : c'est la preuve que le
 * jeton émis par l'API désigne le bon compte avec le bon rôle, ce qu'aucun test isolé ne montre (les autres tests
 * d'intégration fabriquent leurs jetons eux-mêmes).
 *
 * <p>L'administrateur est obtenu comme en production : amorcé au démarrage du contexte ({@code AmorcageAdministrateur},
 * propriétés {@code kartier.admin.email} et {@code kartier.admin.mot-de-passe}), puis connecté par l'API. Le compte du
 * seed V7, dont le mot de passe est publié dans le dépôt, est verrouillé par V12 (#23).
 *
 * <p>Les règles encore ouvertes ne sont pas figées ici : casse des adresses (#78), politique de mot de passe (#35),
 * connexion d'un compte désactivé (#29).
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthentificationParcoursIT extends AvecPostgresReel {

    private static final String SECRET_JWT = base64Aleatoire(48);
    private static final String EMAIL_ADMIN = "admin-" + UUID.randomUUID() + "@example.test";
    private static final String MOT_DE_PASSE_ADMIN = base64Aleatoire(24);
    private static final String MOT_DE_PASSE = "Une-phrase-de-passe-solide-2026";

    /** Compte créé par V7 avec ce mot de passe, publié dans le dépôt depuis ; V12 l'a rendu inutilisable (#23). */
    private static final String EMAIL_SEED_V7 = "admin@kartier.com";
    private static final String MOT_DE_PASSE_PUBLIC_V7 = "Admin@2024";

    @DynamicPropertySource
    static void configuration(DynamicPropertyRegistry proprietes) {
        proprietes.add("kartier.jwt.secret", () -> SECRET_JWT);
        proprietes.add("kartier.admin.email", () -> EMAIL_ADMIN);
        proprietes.add("kartier.admin.mot-de-passe", () -> MOT_DE_PASSE_ADMIN);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder encodeur;

    @Autowired
    private ObjectMapper json;

    @Test
    @DisplayName("inscription d'un client et d'un prestataire : 201, compte actif non vérifié, mot de passe haché (BCrypt) ; "
        + "le jeton reçu ouvre les endpoints de son rôle et pas ceux de l'autre")
    void inscription() throws Exception {
        String emailClient = adresse();
        JsonNode client = reponse(inscrire("Awa Koné", emailClient, "0700000001", MOT_DE_PASSE, "CLIENT"), 201);
        assertThat(champs(client)).containsExactlyInAnyOrder("token", "userId", "nom", "email", "role");
        assertThat(client.get("nom").asText()).isEqualTo("Awa Koné");
        assertThat(client.get("email").asText()).isEqualTo(emailClient);
        assertThat(client.get("role").asText()).isEqualTo("CLIENT");

        Map<String, Object> ligne = jdbc.queryForMap(
            "SELECT nom, email, telephone, password, role, actif, verifie FROM users WHERE id = ?", identifiant(client));
        assertThat(ligne).containsEntry("nom", "Awa Koné").containsEntry("email", emailClient)
            .containsEntry("telephone", "0700000001").containsEntry("role", "CLIENT")
            .containsEntry("actif", true).containsEntry("verifie", false);
        String hache = (String) ligne.get("password");
        assertThat(hache).as("haché BCrypt, jamais le mot de passe lui-même").startsWith("$2").doesNotContain(MOT_DE_PASSE);
        assertThat(encodeur.matches(MOT_DE_PASSE, hache)).isTrue();

        String jetonClient = client.get("token").asText();
        assertThat(reponse(avecJeton(get("/api/v1/demandes/mes-demandes"), jetonClient), 200)).isEmpty();
        erreur(avecJeton(get("/api/v1/demandes/recues"), jetonClient), 403, "ACCES_REFUSE");

        JsonNode prestataire = reponse(inscrire("Koffi Yao", adresse(), null, MOT_DE_PASSE, "PRESTATAIRE"), 201);
        assertThat(prestataire.get("role").asText()).isEqualTo("PRESTATAIRE");
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE id = ?", String.class, identifiant(prestataire)))
            .isEqualTo("PRESTATAIRE");
        String jetonPrestataire = prestataire.get("token").asText();
        assertThat(reponse(avecJeton(get("/api/v1/demandes/recues"), jetonPrestataire), 200)).isEmpty();
        erreur(avecJeton(get("/api/v1/demandes/mes-demandes"), jetonPrestataire), 403, "ACCES_REFUSE");
    }

    @Test
    @DisplayName("connexion : 200 pour le compte et le rôle de l'inscription ; le jeton de connexion ouvre les endpoints du rôle")
    void connexion() throws Exception {
        String email = adresse();
        JsonNode inscrit = reponse(inscrire("Mariam Traoré", email, null, MOT_DE_PASSE, "PRESTATAIRE"), 201);

        JsonNode connecte = reponse(connecter(email, MOT_DE_PASSE), 200);

        assertThat(champs(connecte)).containsExactlyInAnyOrder("token", "userId", "nom", "email", "role");
        assertThat(connecte.get("userId").asText()).isEqualTo(inscrit.get("userId").asText());
        assertThat(connecte.get("email").asText()).isEqualTo(email);
        assertThat(connecte.get("nom").asText()).isEqualTo("Mariam Traoré");
        assertThat(connecte.get("role").asText()).isEqualTo("PRESTATAIRE");
        String jeton = connecte.get("token").asText();
        assertThat(reponse(avecJeton(get("/api/v1/demandes/recues"), jeton), 200)).isEmpty();
        erreur(avecJeton(get("/api/v1/demandes/mes-demandes"), jeton), 403, "ACCES_REFUSE");
    }

    @Test
    @DisplayName("connexion refusée : mot de passe erroné et adresse inconnue donnent le même 401, au même message, sans jeton ; "
        + "corps incomplet 400")
    void connexionRefusee() throws Exception {
        String email = adresse();
        reponse(inscrire("Client Test", email, null, MOT_DE_PASSE, "CLIENT"), 201);

        JsonNode mauvaisMotDePasse = erreur(connecter(email, MOT_DE_PASSE + "!"), 401, "IDENTIFIANTS_INVALIDES");
        JsonNode adresseInconnue = erreur(connecter(adresse(), MOT_DE_PASSE), 401, "IDENTIFIANTS_INVALIDES");

        assertThat(mauvaisMotDePasse.get("message").asText()).isEqualTo("Email ou mot de passe incorrect")
            .isEqualTo(adresseInconnue.get("message").asText());
        assertThat(mauvaisMotDePasse.has("token")).isFalse();
        assertThat(adresseInconnue.has("token")).isFalse();
        erreur(connecter(email, ""), 400, "VALIDATION_ECHOUEE");
    }

    @Test
    @DisplayName("rôle ADMIN, inconnu, numérique ou absent à l'inscription : 400 qui ne cite jamais ADMIN ; aucun compte créé (#20)")
    void roleRefuseALInscription() throws Exception {
        for (String role : List.of("\"ADMIN\"", "\"admin\"", "\"SUPERUTILISATEUR\"", "2", "null")) {
            String email = adresse();

            JsonNode refus = erreur(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(corpsInscription("Candidat", email, null, MOT_DE_PASSE, role)), 400, "VALIDATION_ECHOUEE");

            assertThat(refus.get("message").asText()).as("rôle %s", role).doesNotContain("ADMIN");
            assertThat(comptes(email)).as("aucun compte pour le rôle %s", role).isZero();
        }
    }

    @Test
    @DisplayName("adresse déjà inscrite : 409 COMPTE_EXISTANT ; le compte d'origine est intact et son mot de passe reste le seul valable")
    void adresseDejaInscrite() throws Exception {
        String email = adresse();
        UUID id = identifiant(reponse(inscrire("Premier Inscrit", email, null, MOT_DE_PASSE, "CLIENT"), 201));
        Map<String, Object> avant = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", id);

        String autreMotDePasse = "Un-autre-mot-de-passe-2026";
        erreur(inscrire("Second Inscrit", email, "0700000002", autreMotDePasse, "PRESTATAIRE"), 409, "COMPTE_EXISTANT");

        assertThat(comptes(email)).isOne();
        assertThat(jdbc.queryForMap("SELECT * FROM users WHERE id = ?", id)).isEqualTo(avant);
        erreur(connecter(email, autreMotDePasse), 401, "IDENTIFIANTS_INVALIDES");
        assertThat(reponse(connecter(email, MOT_DE_PASSE), 200).get("role").asText()).isEqualTo("CLIENT");
    }

    @Test
    @DisplayName("administrateur amorcé au démarrage : connexion 200 (ADMIN) et administration ouverte ; le seed V7 au mot de passe "
        + "public est refusé (V12, #23) ; un client n'entre pas dans l'administration")
    void connexionAdministrateur() throws Exception {
        assertThat(jdbc.queryForMap("SELECT role, actif FROM users WHERE email = ?", EMAIL_ADMIN))
            .containsEntry("role", "ADMIN").containsEntry("actif", true);

        JsonNode admin = reponse(connecter(EMAIL_ADMIN, MOT_DE_PASSE_ADMIN), 200);

        assertThat(admin.get("role").asText()).isEqualTo("ADMIN");
        String jeton = admin.get("token").asText();
        assertThat(reponse(avecJeton(get("/api/v1/admin/stats"), jeton), 200).get("totalUsers").asLong()).isPositive();
        assertThat(reponse(avecJeton(get("/api/v1/admin/users"), jeton), 200).isArray()).isTrue();
        erreur(avecJeton(get("/api/v1/demandes/mes-demandes"), jeton), 403, "ACCES_REFUSE");

        erreur(connecter(EMAIL_SEED_V7, MOT_DE_PASSE_PUBLIC_V7), 401, "IDENTIFIANTS_INVALIDES");

        String jetonClient = reponse(inscrire("Client Curieux", adresse(), null, MOT_DE_PASSE, "CLIENT"), 201).get("token").asText();
        erreur(avecJeton(get("/api/v1/admin/stats"), jetonClient), 403, "ACCES_REFUSE");
        erreur(avecJeton(get("/api/v1/admin/users"), jetonClient), 403, "ACCES_REFUSE");
    }

    // --- Outils ----------------------------------------------------------------------------------------------------------

    private MockHttpServletRequestBuilder inscrire(String nom, String email, String telephone, String motDePasse, String role) {
        return post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content(corpsInscription(nom, email, telephone, motDePasse, "\"" + role + "\""));
    }

    /** {@code role} est écrit tel quel dans le JSON : {@code "\"CLIENT\""}, {@code "2"} ou {@code "null"}. */
    private String corpsInscription(String nom, String email, String telephone, String motDePasse, String role) {
        return """
            {"nom": %s, "email": %s, "telephone": %s, "password": %s, "role": %s}
            """.formatted(texte(nom), texte(email), texte(telephone), texte(motDePasse), role);
    }

    private MockHttpServletRequestBuilder connecter(String email, String motDePasse) {
        return post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\": %s, \"password\": %s}".formatted(texte(email), texte(motDePasse)));
    }

    private static MockHttpServletRequestBuilder avecJeton(MockHttpServletRequestBuilder requete, String jeton) {
        return requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton);
    }

    /** Exécute la requête, vérifie le statut et rend le corps JSON. */
    private JsonNode reponse(MockHttpServletRequestBuilder requete, int statut) throws Exception {
        MvcResult resultat = mvc.perform(requete).andReturn();
        String corps = resultat.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(resultat.getResponse().getStatus()).as("statut (corps : %s)", corps).isEqualTo(statut);
        return json.readTree(corps);
    }

    /** Exécute la requête et vérifie la forme commune de l'erreur (ADR 0009) : statut, code, corrélation de l'en-tête. */
    private JsonNode erreur(MockHttpServletRequestBuilder requete, int statut, String code) throws Exception {
        MvcResult resultat = mvc.perform(requete).andReturn();
        String corps = resultat.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(resultat.getResponse().getStatus()).as("statut (corps : %s)", corps).isEqualTo(statut);
        JsonNode erreur = json.readTree(corps);
        assertThat(erreur.get("status").asInt()).isEqualTo(statut);
        assertThat(erreur.get("code").asText()).isEqualTo(code);
        assertThat(erreur.get("correlationId").asText()).isNotBlank()
            .isEqualTo(resultat.getResponse().getHeader("X-Correlation-Id"));
        return erreur;
    }

    private String texte(String valeur) {
        try {
            return json.writeValueAsString(valeur);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private int comptes(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email);
    }

    private static UUID identifiant(JsonNode authentification) {
        return UUID.fromString(authentification.get("userId").asText());
    }

    private static List<String> champs(JsonNode noeud) {
        return StreamSupport.stream(((Iterable<String>) noeud::fieldNames).spliterator(), false).toList();
    }

    private static String adresse() {
        return UUID.randomUUID() + "@example.test";
    }

    private static String base64Aleatoire(int octets) {
        byte[] valeur = new byte[octets];
        new SecureRandom().nextBytes(valeur);
        return Base64.getEncoder().encodeToString(valeur);
    }
}
