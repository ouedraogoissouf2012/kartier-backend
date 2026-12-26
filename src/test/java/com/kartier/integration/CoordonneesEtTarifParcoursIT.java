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
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Coordonnées d'une demande et tarif d'un service (#33) sur l'application complète : vrai jeton JWT, contrôleurs, use
 * cases, domaine, adapters JPA, PostgreSQL migré par Flyway (V27). Une saisie refusée n'écrit rien ; une saisie acceptée
 * est relue en base telle que le domaine l'a jugée (tarif en francs entiers, BIGINT).
 *
 * <p>Avant #33, {@code "latitude": "Infinity"} était enregistrée telle quelle : le surge pricing (et la heatmap) calculaient
 * ensuite {@code sin(radians('Infinity'))}, que PostgreSQL refuse, et répondaient 500 à tout le monde.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CoordonneesEtTarifParcoursIT extends AvecPostgresReel {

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

    private double latitude;
    private double longitude;
    private UUID quartier;
    private UUID client;
    private UUID prestataire;

    /** Un quartier loin de toute autre donnée : la base des {@code *IT} est partagée. */
    @BeforeEach
    void donnees() {
        ThreadLocalRandom hasard = ThreadLocalRandom.current();
        latitude = -60 + hasard.nextDouble() * 30;
        longitude = -170 + hasard.nextDouble() * 340;
        quartier = UUID.randomUUID();
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude, rayon_km) VALUES (?, ?, 'Test', ?, ?, 2.0)",
            quartier, "Quartier " + quartier, latitude, longitude);
        client = utilisateur(UserRole.CLIENT, null);
        prestataire = utilisateur(UserRole.PRESTATAIRE, quartier);
    }

    @Test
    @DisplayName("demande : coordonnées hors bornes, non finies ou seules refusées (400), rien d'écrit ; le surge du quartier reste calculable")
    void coordonneesDeLaDemande() throws Exception {
        for (String coordonnees : List.of(
            "\"latitude\": 90.000001, \"longitude\": 0",
            "\"latitude\": \"Infinity\", \"longitude\": %s".formatted(longitude),
            "\"latitude\": 1e400, \"longitude\": %s".formatted(longitude),
            "\"latitude\": \"NaN\", \"longitude\": %s".formatted(longitude),
            "\"latitude\": %s, \"longitude\": -180.000001".formatted(latitude),
            "\"latitude\": %s".formatted(latitude))) {
            creerDemande(coordonnees)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COORDONNEES_INVALIDES"));
        }
        assertThat(demandesDuClient()).as("aucune demande refusée n'est écrite").isZero();

        creerDemande("\"latitude\": %s, \"longitude\": %s".formatted(latitude, longitude)).andExpect(status().isCreated());
        creerDemande("\"latitude\": -90, \"longitude\": 180").andExpect(status().isCreated());
        creerDemande("\"adresse\": \"Sans position\"").andExpect(status().isCreated());

        assertThat(jdbc.queryForList("SELECT latitude, longitude FROM demandes WHERE client_id = ? ORDER BY latitude NULLS LAST", client))
            .containsExactly(
                Map.of("latitude", -90.0, "longitude", 180.0),
                Map.of("latitude", latitude, "longitude", longitude),
                nulles());
        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", quartier.toString()).header(HttpHeaders.AUTHORIZATION,
                "Bearer " + jeton(client, UserRole.CLIENT)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.demandesOuvertes").value(1));
    }

    @Test
    @DisplayName("service : tarif nul, négatif, décimal, démesuré ou illisible refusé (400), rien d'écrit ; accepté en francs entiers partout")
    void tarifDuService() throws Exception {
        for (String tarif : List.of("0", "-1", "15000.5", "10000001", "1e12", "\"NaN\"")) {
            publier(tarif)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ECHOUEE"));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM services_offerts WHERE prestataire_id = ?", Long.class, prestataire))
            .as("aucun service refusé n'est écrit").isZero();

        JsonNode publie = lire(publier("15000.0").andExpect(status().isCreated()));
        publier(null).andExpect(status().isCreated());

        assertThat(publie.get("tarif").isIntegralNumber()).as("tarif publié : %s", publie).isTrue();
        assertThat(publie.get("tarif").longValue()).isEqualTo(15_000L);
        assertThat(jdbc.queryForList("SELECT tarif FROM services_offerts WHERE prestataire_id = ? ORDER BY tarif NULLS LAST",
            Long.class, prestataire)).containsExactly(15_000L, null);

        JsonNode profil = lire(mvc.perform(get("/api/v1/users/me")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton(prestataire, UserRole.PRESTATAIRE))).andExpect(status().isOk()));
        assertThat(profil.get("services")).extracting(s -> s.get("tarif").toString()).containsExactlyInAnyOrder("15000", "null");

        JsonNode trouves = lire(mvc.perform(get("/api/v1/services/search")
                .param("lat", String.valueOf(latitude)).param("lon", String.valueOf(longitude)).param("rayon", "1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton(client, UserRole.CLIENT)))
            .andExpect(status().isOk()));
        assertThat(trouves).extracting(s -> s.get("tarif").toString()).containsExactlyInAnyOrder("15000", "null");
    }

    private static Map<String, Object> nulles() {
        Map<String, Object> ligne = new java.util.HashMap<>();
        ligne.put("latitude", null);
        ligne.put("longitude", null);
        return ligne;
    }

    private long demandesDuClient() {
        return jdbc.queryForObject("SELECT count(*) FROM demandes WHERE client_id = ?", Long.class, client);
    }

    private ResultActions creerDemande(String champs) throws Exception {
        return mvc.perform(post("/api/v1/demandes")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton(client, UserRole.CLIENT))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"categorie\": \"PLOMBERIE\", \"titre\": \"Fuite\", " + champs + "}"));
    }

    /** Tarif écrit tel quel dans le corps ; {@code null} : sans tarif. */
    private ResultActions publier(String tarif) throws Exception {
        return mvc.perform(post("/api/v1/services")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton(prestataire, UserRole.PRESTATAIRE))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"categorie\": \"PLOMBERIE\", \"titre\": \"Réparation de fuite\""
                + (tarif == null ? "" : ", \"tarif\": " + tarif) + "}"));
    }

    private JsonNode lire(ResultActions reponse) throws Exception {
        return json.readTree(reponse.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private UUID utilisateur(UserRole role, UUID quartierId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role, quartier_id) VALUES (?, ?, ?, '!aucune-connexion', ?, ?)",
            id, role.name() + " " + id, id + "@example.test", role.name(), quartierId);
        return id;
    }

    private String jeton(UUID id, UserRole role) {
        return jetons.generateToken(User.builder().id(id).email(id + "@example.test").role(role).build());
    }
}
