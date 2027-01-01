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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Administration (#30) sur l'application complète : statistiques de la plateforme et liste des comptes, lues en base par
 * les adapters JPA, réservées au rôle ADMIN. Les statistiques sont comparées à un oracle SQL indépendant, puis à leurs
 * écarts exacts après une inscription de chaque rôle, un service et une demande : la base est partagée par tous les
 * {@code *IT} (jouées l'une après l'autre), seules ces deux mesures ont un sens.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdministrationParcoursIT extends AvecPostgresReel {

    private static final String SECRET_JWT = secretAleatoire();
    private static final String MOT_DE_PASSE = "Une-phrase-de-passe-solide-2026";
    private static final List<String> CHAMPS_STATISTIQUES =
        List.of("totalUsers", "totalPrestataires", "totalClients", "totalServices", "totalDemandes");

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        proprietes.add("kartier.jwt.secret", () -> SECRET_JWT);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private ObjectMapper json;

    private Acteur admin;

    @BeforeEach
    void donnees() {
        admin = acteur(UserRole.ADMIN, true, false);
    }

    @Test
    @DisplayName("statistiques : chaque compteur est celui de la base ; une inscription de chaque rôle, un service et une demande "
        + "les font avancer d'exactement un")
    void statistiques() throws Exception {
        Map<String, Long> avant = statistiques(admin.jeton());
        assertThat(avant).isEqualTo(oracle());

        JsonNode prestataire = appel(inscrire("PRESTATAIRE"), null, 201);
        JsonNode client = appel(inscrire("CLIENT"), null, 201);
        appel(post("/api/v1/services").contentType(MediaType.APPLICATION_JSON)
            .content("{\"categorie\": \"PLOMBERIE\", \"titre\": \"Réparation de fuite\", \"tarif\": 15000}"),
            prestataire.get("token").asText(), 201);
        appel(post("/api/v1/demandes").contentType(MediaType.APPLICATION_JSON)
            .content("{\"prestataireId\": \"%s\", \"categorie\": \"PLOMBERIE\", \"titre\": \"Fuite\"}"
                .formatted(prestataire.get("userId").asText())),
            client.get("token").asText(), 201);

        Map<String, Long> apres = statistiques(admin.jeton());
        assertThat(apres).isEqualTo(oracle());
        assertThat(ecarts(avant, apres)).isEqualTo(Map.of(
            "totalUsers", 2L, "totalPrestataires", 1L, "totalClients", 1L, "totalServices", 1L, "totalDemandes", 1L));
    }

    @Test
    @DisplayName("liste des comptes : tous les comptes, chacun avec son rôle, son activation et sa vérification tels qu'en base ; "
        + "ni mot de passe ni haché dans la réponse")
    void listeDesComptes() throws Exception {
        Acteur prestataireVerifie = acteur(UserRole.PRESTATAIRE, true, true);
        Acteur clientDesactive = acteur(UserRole.CLIENT, false, false);

        MvcResult resultat = executer(get("/api/v1/admin/users"), admin.jeton());
        String corps = resultat.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(resultat.getResponse().getStatus()).as("statut (corps : %s)", corps).isEqualTo(200);
        List<JsonNode> comptes = StreamSupport.stream(json.readTree(corps).spliterator(), false).toList();

        assertThat(comptes).hasSize(jdbc.queryForObject("SELECT count(*) FROM users", Integer.class));
        assertThat(comptes).allSatisfy(compte -> assertThat(champs(compte)).containsExactlyInAnyOrder(
            "id", "nom", "email", "telephone", "role", "actif", "verifie", "createdAt"));
        assertThat(corps).doesNotContain("password").doesNotContain("$2a$").doesNotContain("!aucune-connexion");

        Map<String, JsonNode> parId = comptes.stream()
            .collect(Collectors.toMap(compte -> compte.get("id").asText(), Function.identity()));
        for (Acteur acteur : List.of(admin, prestataireVerifie, clientDesactive)) {
            JsonNode compte = parId.get(acteur.id().toString());
            assertThat(compte).as("compte %s listé", acteur.id()).isNotNull();
            Map<String, Object> ligne = jdbc.queryForMap("SELECT email, role, actif, verifie FROM users WHERE id = ?", acteur.id());
            assertThat(compte.get("email").asText()).isEqualTo(ligne.get("email"));
            assertThat(compte.get("role").asText()).isEqualTo(ligne.get("role"));
            assertThat(compte.get("actif").asBoolean()).isEqualTo(ligne.get("actif"));
            assertThat(compte.get("verifie").asBoolean()).isEqualTo(ligne.get("verifie"));
        }
        assertThat(parId.get(prestataireVerifie.id().toString()).get("verifie").asBoolean()).isTrue();
        assertThat(parId.get(clientDesactive.id().toString()).get("actif").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("réservé aux administrateurs : un client et un prestataire reçoivent 403 ACCES_REFUSE sur les statistiques et "
        + "sur la liste des comptes")
    void reserveAuxAdministrateurs() throws Exception {
        for (Acteur refuse : List.of(acteur(UserRole.CLIENT, true, false), acteur(UserRole.PRESTATAIRE, true, true))) {
            for (String chemin : List.of("/api/v1/admin/stats", "/api/v1/admin/users")) {
                MvcResult resultat = executer(get(chemin), refuse.jeton());
                assertThat(resultat.getResponse().getStatus()).as("%s", chemin).isEqualTo(403);
                JsonNode erreur = json.readTree(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8));
                assertThat(erreur.get("code").asText()).isEqualTo("ACCES_REFUSE");
                assertThat(erreur.has("totalUsers")).isFalse();
            }
        }
    }

    // --- Outils ----------------------------------------------------------------------------------------------------------

    private Map<String, Long> statistiques(String jeton) throws Exception {
        JsonNode reponse = appel(get("/api/v1/admin/stats"), jeton, 200);
        assertThat(champs(reponse)).containsExactlyInAnyOrderElementsOf(CHAMPS_STATISTIQUES);
        Map<String, Long> valeurs = new LinkedHashMap<>();
        CHAMPS_STATISTIQUES.forEach(champ -> valeurs.put(champ, reponse.get(champ).asLong()));
        return valeurs;
    }

    /** Les mêmes compteurs, calculés en SQL sans passer par l'application. */
    private Map<String, Long> oracle() {
        Map<String, Long> valeurs = new LinkedHashMap<>();
        valeurs.put("totalUsers", compter("SELECT count(*) FROM users"));
        valeurs.put("totalPrestataires", compter("SELECT count(*) FROM users WHERE role = 'PRESTATAIRE'"));
        valeurs.put("totalClients", compter("SELECT count(*) FROM users WHERE role = 'CLIENT'"));
        valeurs.put("totalServices", compter("SELECT count(*) FROM services_offerts"));
        valeurs.put("totalDemandes", compter("SELECT count(*) FROM demandes"));
        return valeurs;
    }

    private long compter(String requete) {
        return jdbc.queryForObject(requete, Long.class);
    }

    private static Map<String, Long> ecarts(Map<String, Long> avant, Map<String, Long> apres) {
        Map<String, Long> ecarts = new LinkedHashMap<>();
        avant.forEach((champ, valeur) -> ecarts.put(champ, apres.get(champ) - valeur));
        return ecarts;
    }

    private static MockHttpServletRequestBuilder inscrire(String role) {
        return post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(
            "{\"nom\": \"Compte %s\", \"email\": \"%s@example.test\", \"password\": \"%s\", \"role\": \"%s\"}"
                .formatted(role, UUID.randomUUID(), MOT_DE_PASSE, role));
    }

    /** Exécute la requête (avec le jeton s'il y en a un), vérifie le statut et rend le corps JSON. */
    private JsonNode appel(MockHttpServletRequestBuilder requete, String jeton, int statut) throws Exception {
        MvcResult resultat = executer(requete, jeton);
        String corps = resultat.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(resultat.getResponse().getStatus()).as("statut (corps : %s)", corps).isEqualTo(statut);
        return json.readTree(corps);
    }

    private MvcResult executer(MockHttpServletRequestBuilder requete, String jeton) throws Exception {
        if (jeton != null) {
            requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton);
        }
        return mvc.perform(requete).andReturn();
    }

    private static List<String> champs(JsonNode noeud) {
        return StreamSupport.stream(((Iterable<String>) noeud::fieldNames).spliterator(), false).toList();
    }

    private Acteur acteur(UserRole role, boolean actif, boolean verifie) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif, verifie) VALUES (?, ?, ?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name(), actif, verifie);
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private static String secretAleatoire() {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        return Base64.getEncoder().encodeToString(secret);
    }

    private record Acteur(UUID id, String jeton) {
    }
}
