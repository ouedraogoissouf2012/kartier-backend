package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Gestion des erreurs (#28) sur l'application complète : vrais jetons JWT, filtres, sécurité, use cases, adapters JPA et
 * PostgreSQL. Chaque constat de l'issue qui répondait 500 répond désormais par un refus typé, et rien n'est écrit en base.
 * Le caractère nul n'est refusé qu'ici en vraie grandeur : c'est PostgreSQL qui ne sait pas l'enregistrer.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GestionErreursParcoursIT extends AvecPostgresReel {

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private ObjectMapper json;

    private Acteur client;
    private Acteur prestataire;
    private Acteur tiers;
    private Acteur admin;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        tiers = acteur(UserRole.CLIENT);
        admin = acteur(UserRole.ADMIN);
    }

    @Test
    @DisplayName("statut d'une demande inconnue : 403, exactement le refus d'une demande d'autrui (500 avant #28)")
    void statutDUneDemandeInconnue() throws Exception {
        UUID demande = demandeOuverte();

        JsonNode inconnue = erreur(put("/api/v1/demandes/{id}/statut", UUID.randomUUID()), client, "{\"statut\": \"ANNULEE\"}",
            403, "ACCES_REFUSE");
        JsonNode dAutrui = erreur(put("/api/v1/demandes/{id}/statut", demande), tiers, "{\"statut\": \"ANNULEE\"}",
            403, "ACCES_REFUSE");

        assertThat(inconnue.get("message").asText()).isEqualTo("Demande inaccessible").isEqualTo(dAutrui.get("message").asText());
        assertThat(jdbc.queryForObject("SELECT statut FROM demandes WHERE id = ?", String.class, demande)).isEqualTo("OUVERTE");
    }

    @Test
    @DisplayName("bascules d'administration : compte inconnu 404, administrateur 403, et l'administrateur reste actif (500 avant #28)")
    void basculesDAdministration() throws Exception {
        UUID inconnu = UUID.randomUUID();

        erreur(put("/api/v1/admin/users/{id}/toggle-actif", inconnu), admin, null, 404, "UTILISATEUR_INTROUVABLE");
        erreur(put("/api/v1/admin/users/{id}/toggle-verifie", inconnu), admin, null, 404, "UTILISATEUR_INTROUVABLE");
        JsonNode administrateur = erreur(put("/api/v1/admin/users/{id}/toggle-actif", admin.id()), admin, null,
            403, "ACCES_REFUSE");

        assertThat(administrateur.get("message").asText()).isEqualTo("Le statut d'un administrateur ne peut pas être modifié");
        assertThat(jdbc.queryForObject("SELECT actif FROM users WHERE id = ?", Boolean.class, admin.id())).isTrue();
    }

    @Test
    @DisplayName("profil d'un identifiant inconnu : 404 (partie « 500 » de #81)")
    void profilInconnu() throws Exception {
        erreur(get("/api/v1/users/{id}/profile", UUID.randomUUID()), client, null, 404, "UTILISATEUR_INTROUVABLE");
    }

    @Test
    @DisplayName("profil avec un quartier inconnu : 400 QUARTIER_INCONNU, le compte est inchangé (violation de clé étrangère, 500 avant #28)")
    void quartierInconnu() throws Exception {
        Map<String, Object> avant = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", client.id());

        erreur(put("/api/v1/users/me"), client, "{\"nom\": \"Awa Koné\", \"quartierId\": \"" + UUID.randomUUID() + "\"}",
            400, "QUARTIER_INCONNU");

        assertThat(jdbc.queryForMap("SELECT * FROM users WHERE id = ?", client.id())).isEqualTo(avant);
    }

    @Test
    @DisplayName("caractère nul dans un texte : 400 qui nomme le champ, rien n'est écrit (« invalid byte sequence », 500 avant #28)")
    void caractereNul() throws Exception {
        JsonNode demande = erreur(post("/api/v1/demandes"), client,
            "{\"categorie\": \"PLOMBERIE\", \"titre\": \"Fuite\\u0000\"}", 400, "VALIDATION_ECHOUEE");
        JsonNode profil = erreur(put("/api/v1/users/me"), client, "{\"nom\": \"Awa\\u0000\"}", 400, "VALIDATION_ECHOUEE");

        assertThat(demande.get("message").asText())
            .isEqualTo("Le champ « titre » contient un caractère nul (U+0000), qui n'est pas accepté");
        assertThat(profil.get("message").asText()).isEqualTo("Le champ « nom » contient un caractère nul (U+0000), qui n'est pas accepté");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM demandes WHERE client_id = ?", Integer.class, client.id())).isZero();
        assertThat(jdbc.queryForObject("SELECT nom FROM users WHERE id = ?", String.class, client.id())).doesNotContain("\u0000");
    }

    @Test
    @DisplayName("route inconnue avec un jeton valide : 404 ; méthode non prise en charge : 405 avec Allow (500 avant #28)")
    void routeEtMethode() throws Exception {
        erreur(get("/api/v1/route-inconnue"), client, null, 404, "ROUTE_INCONNUE");
        MvcResult methode = executer(delete("/api/v1/demandes/mes-demandes"), client, null);

        assertThat(methode.getResponse().getStatus()).isEqualTo(405);
        assertThat(methode.getResponse().getHeader(HttpHeaders.ALLOW)).isEqualTo("GET");
        assertThat(json.readTree(methode.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("code").asText()).isEqualTo("METHODE_NON_AUTORISEE");
    }

    // --- Outils ----------------------------------------------------------------------------------------------------------

    private UUID demandeOuverte() throws Exception {
        MvcResult creee = executer(post("/api/v1/demandes"), client,
            "{\"prestataireId\": \"" + prestataire.id() + "\", \"categorie\": \"PLOMBERIE\", \"titre\": \"Fuite sous l'évier\"}");
        assertThat(creee.getResponse().getStatus()).isEqualTo(201);
        return UUID.fromString(json.readTree(creee.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asText());
    }

    private MvcResult executer(MockHttpServletRequestBuilder requete, Acteur acteur, String corps) throws Exception {
        requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton());
        if (corps != null) {
            requete.contentType(MediaType.APPLICATION_JSON).content(corps);
        }
        return mvc.perform(requete).andReturn();
    }

    /** Exécute la requête et vérifie la forme commune de l'erreur : statut, code, corrélation identique à l'en-tête. */
    private JsonNode erreur(MockHttpServletRequestBuilder requete, Acteur acteur, String corps, int statut, String code)
        throws Exception {
        MvcResult resultat = executer(requete, acteur, corps);
        assertThat(resultat.getResponse().getStatus()).as("statut").isEqualTo(statut);
        JsonNode erreur = json.readTree(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(erreur.get("status").asInt()).isEqualTo(statut);
        assertThat(erreur.get("code").asText()).isEqualTo(code);
        assertThat(erreur.get("correlationId").asText()).isNotBlank()
            .isEqualTo(resultat.getResponse().getHeader("X-Correlation-Id"));
        return erreur;
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, ?, ?, TRUE)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private record Acteur(UUID id, String jeton) {
    }
}
