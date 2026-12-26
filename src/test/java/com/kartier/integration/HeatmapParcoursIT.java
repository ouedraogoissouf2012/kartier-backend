package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.HorlogeDecalable;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Heatmap des demandes (#15) sur l'application complète : vrais jetons, filtre de sécurité, contrôleur, use case, cache,
 * adapter, PostgreSQL migré par Flyway. Demandes, changements de statut et notes passent par l'API. L'horloge du contexte
 * est l'horloge réelle avancée à volonté ({@link HorlogeDecalable}) : l'expiration du cache se vérifie sans attendre une
 * heure, et seulement si le cache lit bien l'horloge injectée. Le coût en requêtes SQL est mesuré par les statistiques de
 * Hibernate.
 *
 * <p>Chaque test avance d'abord l'horloge de deux heures : les entrées laissées en cache par un autre test du même
 * contexte sont expirées. Les quartiers de chaque test sont dans une zone vierge (70° N, 3° de longitude d'écart) ; la
 * fenêtre contient aussi les demandes récentes des autres tests : seuls les quartiers du test sont lus.
 */
@SpringBootTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureMockMvc
class HeatmapParcoursIT extends AvecPostgresReel {

    private static final AtomicInteger ZONES = new AtomicInteger();
    private static final double LATITUDE = 70.0;
    private static final double KM_PAR_DEGRE = 111.195;
    private static final String URL = "/api/v1/admin/analytics/heatmap";

    @TestConfiguration
    static class HorlogeDuParcours {
        @Bean
        @Primary
        HorlogeDecalable horlogeDecalable() {
            return new HorlogeDecalable();
        }
    }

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

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private HorlogeDecalable horloge;

    private double longitude;
    private Acteur admin;
    private Acteur client;
    private Acteur prestataire;

    @BeforeEach
    void donnees() {
        horloge.avancer(Duration.ofHours(2));
        longitude = -170.0 + 3.0 * ZONES.getAndIncrement();
        admin = acteur(UserRole.ADMIN, true);
        client = acteur(UserRole.CLIENT, true);
        prestataire = acteur(UserRole.PRESTATAIRE, true);
    }

    @Test
    @DisplayName("demandes, statuts et notes par l'API : comptes par quartier, dominante, satisfaction sur les seules notes révélées")
    void agregats() throws Exception {
        UUID angre = quartier("Angré", 0, 2.0);
        UUID riviera = quartier("Riviera", 20, 2.0);
        // Angré : 5 demandes de plomberie terminées, notées par les deux parties (notes du client révélées) : 5, 5, 4, 3, 1.
        for (int note : new int[] {5, 5, 4, 3, 1}) {
            UUID demande = creerDemande("PLOMBERIE", 0.1, prestataire.id());
            terminer(demande);
            noter(demande, client, note);
            noter(demande, prestataire, 4);
        }
        // Une demande terminée notée 5 par le client seul : note pas encore révélée (clôture + 72 h), elle ne compte pas.
        UUID nonRevelee = creerDemande("MENAGE", 0.2, prestataire.id());
        terminer(nonRevelee);
        noter(nonRevelee, client, 5);
        // Deux demandes ouvertes et une annulée : toutes comptent comme demandes.
        creerDemande("MENAGE", -0.3, null);
        creerDemande("MENAGE", 0.4, null);
        UUID annulee = creerDemande("MENAGE", 0.5, prestataire.id());
        changerStatut(annulee, client, "ANNULEE");
        // Riviera : égalité 2 contre 2 entre CUISINE et JARDINAGE, aucune note.
        for (String categorie : new String[] {"JARDINAGE", "CUISINE", "JARDINAGE", "CUISINE"}) {
            creerDemande(categorie, 20.1, null);
        }

        JsonNode heatmap = lire(admin, "7j");

        JsonNode cellule = cellule(heatmap, angre);
        assertThat(cellule.get("nom").asText()).isEqualTo("Angré");
        assertThat(cellule.get("demandes").asLong()).isEqualTo(9);
        assertThat(cellule.get("categorieDominante").asText()).isEqualTo("PLOMBERIE");
        assertThat(cellule.get("categories").toString())
            .isEqualTo("[{\"categorie\":\"PLOMBERIE\",\"demandes\":5},{\"categorie\":\"MENAGE\",\"demandes\":4}]");
        assertThat(cellule.get("satisfaction").toString())
            .isEqualTo("{\"statut\":\"CALCULE\",\"taux\":60.0,\"notes\":5,\"notesSatisfaisantes\":3}");

        JsonNode autre = cellule(heatmap, riviera);
        assertThat(autre.get("demandes").asLong()).isEqualTo(4);
        assertThat(autre.get("categorieDominante").asText()).isEqualTo("CUISINE");
        assertThat(autre.get("satisfaction").toString())
            .isEqualTo("{\"statut\":\"NON_CALCULE\",\"taux\":null,\"notes\":0,\"notesSatisfaisantes\":null}");

        LocalDateTime calculeLe = LocalDateTime.parse(heatmap.get("calculeLe").asText());
        assertThat(LocalDateTime.parse(heatmap.get("valableJusqua").asText())).isEqualTo(calculeLe.plusHours(1));
        assertThat(LocalDateTime.parse(heatmap.get("debut").asText())).isEqualTo(calculeLe.minusDays(7));
        JsonNode couverture = heatmap.get("couverture");
        assertThat(couverture.get("demandes").asLong()).isEqualTo(couverture.get("rattachees").asLong()
            + couverture.get("sansCoordonnees").asLong() + couverture.get("horsZone").asLong());
        assertThat(couverture.get("rattachees").asLong()).isGreaterThanOrEqualTo(13);
    }

    @Test
    @DisplayName("cache : une période sert le même calcul pendant une heure de l'horloge injectée, puis recalcule ; une lecture servie coûte une requête")
    void cacheDUneHeure() throws Exception {
        UUID cocody = quartier("Cocody", 0, 2.0);
        creerDemande("PLOMBERIE", 0.1, null);
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistiques.clear();
        JsonNode premiere = lire(admin, "7j");
        String calculeLe = premiere.get("calculeLe").asText();
        assertThat(cellule(premiere, cocody).get("demandes").asLong()).isEqualTo(1);
        assertThat(statistiques.getPrepareStatementCount()).as("calcul : vérification de session (#29) + administrateur + heatmap").isEqualTo(3);

        creerDemande("PLOMBERIE", 0.2, null);
        statistiques.clear();
        JsonNode servie = lire(admin, "7j");
        assertThat(servie.get("calculeLe").asText()).isEqualTo(calculeLe);
        assertThat(cellule(servie, cocody).get("demandes").asLong()).as("calcul servi tel quel").isEqualTo(1);
        assertThat(statistiques.getPrepareStatementCount()).as("lecture servie : vérification de session (#29) + administrateur").isEqualTo(2);

        JsonNode trenteJours = lire(admin, "30j");
        assertThat(cellule(trenteJours, cocody).get("demandes").asLong()).as("30j : sa propre entrée").isEqualTo(2);

        horloge.avancer(Duration.ofMinutes(59));
        assertThat(lire(admin, "7j").get("calculeLe").asText()).isEqualTo(calculeLe);

        horloge.avancer(Duration.ofMinutes(1));
        statistiques.clear();
        JsonNode recalculee = lire(admin, "7j");
        assertThat(LocalDateTime.parse(recalculee.get("calculeLe").asText()))
            .isAfterOrEqualTo(LocalDateTime.parse(calculeLe).plusHours(1));
        assertThat(cellule(recalculee, cocody).get("demandes").asLong()).isEqualTo(2);
        assertThat(statistiques.getPrepareStatementCount()).as("recalcul : vérification de session (#29) + administrateur + heatmap").isEqualTo(3);
    }

    @Test
    @DisplayName("un calcul coûte deux requêtes (administrateur, heatmap), quel que soit le nombre de quartiers, de demandes et de notes")
    void requetesConstantes() throws Exception {
        UUID premier = quartier("Quartier 0", 0, 2.0);
        for (int i = 1; i < 12; i++) {
            quartier("Quartier " + i, 5.0 * i, 2.0);
        }
        for (int i = 0; i < 30; i++) {
            UUID demande = demandeEnBase(5.0 * (i % 12) + 0.1, "TERMINEE");
            noteRevelee(demande, 1 + i % 5);
        }
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistiques.clear();
        JsonNode heatmap = lire(admin, "90j");

        assertThat(cellule(heatmap, premier).get("demandes").asLong()).isEqualTo(3);
        assertThat(statistiques.getPrepareStatementCount()).as("instructions préparées (vérification de session (#29) + administrateur + heatmap)").isEqualTo(3);
        assertThat(statistiques.getQueryExecutionCount()).as("requêtes exécutées (état du compte, #29, + la heatmap)").isEqualTo(2);
        assertThat(statistiques.getEntityLoadCount()).as("entités chargées (l'administrateur)").isEqualTo(1);
    }

    @Test
    @DisplayName("client, prestataire, sans jeton : 403 ; administrateur désactivé en base : 403 ; période invalide ou absente : 400")
    void refus() throws Exception {
        heatmap(client, "7j").andExpect(status().isForbidden());
        heatmap(prestataire, "7j").andExpect(status().isForbidden());
        mvc.perform(get(URL).param("periode", "7j")).andExpect(status().isForbidden());

        Acteur desactive = acteur(UserRole.ADMIN, false);
        // Administrateur désactivé : son jeton est refusé dès le filtre depuis #29.
        heatmap(desactive, "7j").andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("COMPTE_DESACTIVE"));

        heatmap(admin, "14j").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Période invalide : valeurs acceptées 7j, 30j, 90j"));
        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.jeton()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Paramètre « periode » manquant"));
    }

    private JsonNode lire(Acteur acteur, String periode) throws Exception {
        String corps = heatmap(acteur, periode).andExpect(status().isOk()).andReturn().getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(corps);
    }

    private ResultActions heatmap(Acteur acteur, String periode) throws Exception {
        return mvc.perform(get(URL).param("periode", periode).header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private static JsonNode cellule(JsonNode heatmap, UUID quartier) {
        for (JsonNode cellule : heatmap.get("quartiers")) {
            if (cellule.get("quartierId").asText().equals(quartier.toString())) {
                return cellule;
            }
        }
        throw new AssertionError("Quartier absent de la heatmap : " + quartier);
    }

    private UUID quartier(String nom, double kmEst, double rayonKm) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude, rayon_km) VALUES (?, ?, 'Abidjan', ?, ?, ?)",
            id, nom, LATITUDE, longitude(kmEst), rayonKm);
        return id;
    }

    private UUID creerDemande(String categorie, double kmEst, UUID prestataireId) throws Exception {
        String corps = """
            {"prestataireId": %s, "categorie": "%s", "titre": "Intervention", "latitude": %s, "longitude": %s}
            """.formatted(prestataireId == null ? "null" : "\"" + prestataireId + "\"", categorie, LATITUDE, longitude(kmEst));
        String reponse = mvc.perform(post("/api/v1/demandes")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content(corps))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(reponse).get("id").asText());
    }

    private void terminer(UUID demande) throws Exception {
        changerStatut(demande, prestataire, "EN_COURS");
        changerStatut(demande, prestataire, "TERMINEE");
    }

    private void changerStatut(UUID demande, Acteur acteur, String statut) throws Exception {
        mvc.perform(put("/api/v1/demandes/{id}/statut", demande)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\": \"" + statut + "\"}"))
            .andExpect(status().isOk());
    }

    private void noter(UUID demande, Acteur evaluateur, int note) throws Exception {
        mvc.perform(post("/api/v1/demandes/{id}/review", demande)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + evaluateur.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\": " + note + "}"))
            .andExpect(status().isCreated());
    }

    private UUID demandeEnBase(double kmEst, String statut) {
        UUID id = UUID.randomUUID();
        Timestamp maintenant = Timestamp.valueOf(LocalDateTime.now(horloge).minusDays(1));
        jdbc.update("""
            INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, latitude, longitude, statut, created_at, updated_at)
            VALUES (?, ?, ?, 'PLOMBERIE', 'Intervention', ?, ?, ?, ?, ?)
            """, id, client.id(), prestataire.id(), LATITUDE, longitude(kmEst), statut, maintenant, maintenant);
        return id;
    }

    private void noteRevelee(UUID demande, int note) {
        Timestamp revelee = Timestamp.valueOf(LocalDateTime.now(horloge).minusHours(1));
        jdbc.update("INSERT INTO evaluations (demande_id, evaluateur_id, evalue_id, note, created_at, revealed_at) "
            + "VALUES (?, ?, ?, ?, ?, ?)", demande, client.id(), prestataire.id(), note, revelee, revelee);
    }

    private double longitude(double kmEst) {
        return longitude + kmEst / (KM_PAR_DEGRE * Math.cos(Math.toRadians(LATITUDE)));
    }

    private Acteur acteur(UserRole role, boolean actif) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name(), actif);
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private record Acteur(UUID id, String jeton) {
    }
}
