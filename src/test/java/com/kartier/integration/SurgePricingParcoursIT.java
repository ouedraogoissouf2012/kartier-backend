package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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

import java.security.SecureRandom;
import java.sql.Timestamp;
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
 * Surge pricing (#14) sur l'application complète : vrais jetons, filtre de sécurité, contrôleur, use case, horloge réelle
 * du contexte ({@code HorlogeConfig}), adapter, PostgreSQL migré par Flyway. Les demandes sont créées par l'API : la date
 * que Hibernate leur donne et l'horloge du calcul s'accordent. Chaque lecture coûte une seule requête SQL, mesurée par
 * les statistiques de Hibernate.
 */
@SpringBootTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureMockMvc
class SurgePricingParcoursIT extends AvecPostgresReel {

    /** Une zone vierge par test (40° S, 2° de longitude d'écart, environ 170 km) : la base est partagée par tous les *IT. */
    private static final AtomicInteger ZONES = new AtomicInteger();
    private static final double LATITUDE = -40.0;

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

    private double longitude;
    private UUID quartier;
    private Acteur client;
    private Acteur prestataire;

    @BeforeEach
    void donnees() {
        longitude = 100.0 + 2.0 * ZONES.getAndIncrement();
        quartier = UUID.randomUUID();
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude, rayon_km) VALUES (?, 'Angré', 'Abidjan', ?, ?, 2.0)",
            quartier, LATITUDE, longitude);
        client = acteur(UserRole.CLIENT, null);
        prestataire = acteur(UserRole.PRESTATAIRE, quartier);
        jdbc.update("INSERT INTO services_offerts (prestataire_id, categorie, titre, disponible) VALUES (?, 'PLOMBERIE', 'Plomberie', TRUE)",
            prestataire.id());
    }

    @Test
    @DisplayName("demandes créées par l'API : borne exacte de 3 sans effet, 4 → ×1,25 ; sortie de la fenêtre ou acceptation : retombe")
    void parcours() throws Exception {
        lire(client).andExpect(status().isOk())
            .andExpect(jsonPath("$.quartierId").value(quartier.toString()))
            .andExpect(jsonPath("$.quartierNom").value("Angré"))
            .andExpect(jsonPath("$.demandesOuvertes").value(0))
            .andExpect(jsonPath("$.prestatairesDisponibles").value(1))
            .andExpect(jsonPath("$.multiplicateur").value(1.00));

        UUID adressee = creerDemande(prestataire.id());
        UUID ancienne = creerDemande(null);
        creerDemande(null);
        lire(client).andExpect(status().isOk())
            .andExpect(jsonPath("$.demandesOuvertes").value(3))
            .andExpect(jsonPath("$.ratio").value(3.00))
            .andExpect(jsonPath("$.palier").value(0))
            .andExpect(jsonPath("$.multiplicateur").value(1.00));

        creerDemande(null);
        lire(prestataire).andExpect(status().isOk())
            .andExpect(jsonPath("$.demandesOuvertes").value(4))
            .andExpect(jsonPath("$.palier").value(1))
            .andExpect(jsonPath("$.multiplicateur").value(1.25));

        reculer(ancienne, LocalDateTime.now().minusHours(23).minusMinutes(59));
        lire(client).andExpect(jsonPath("$.multiplicateur").value(1.25));
        reculer(ancienne, LocalDateTime.now().minusHours(24).minusMinutes(1));
        lire(client).andExpect(status().isOk())
            .andExpect(jsonPath("$.demandesOuvertes").value(3))
            .andExpect(jsonPath("$.multiplicateur").value(1.00));

        creerDemande(null);
        lire(client).andExpect(jsonPath("$.multiplicateur").value(1.25));
        mvc.perform(put("/api/v1/demandes/{id}/statut", adressee)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\": \"EN_COURS\"}"))
            .andExpect(status().isOk());
        lire(client).andExpect(status().isOk())
            .andExpect(jsonPath("$.demandesOuvertes").value(3))
            .andExpect(jsonPath("$.multiplicateur").value(1.00));
    }

    @Test
    @DisplayName("une seule requête SQL de calcul par lecture (plus la vérification de session, #29), quel que soit le nombre de "
        + "demandes et de prestataires")
    void uneSeuleRequete() throws Exception {
        for (int i = 0; i < 12; i++) {
            creerDemande(null);
        }
        acteur(UserRole.PRESTATAIRE, quartier);
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistiques.clear();
        lire(client).andExpect(status().isOk())
            .andExpect(jsonPath("$.demandesOuvertes").value(12))
            .andExpect(jsonPath("$.prestatairesDisponibles").value(1))
            .andExpect(jsonPath("$.multiplicateur").value(2.00));

        assertThat(statistiques.getPrepareStatementCount()).as("requêtes préparées (vérification de session, #29, + tension)")
            .isEqualTo(2);
        assertThat(statistiques.getQueryExecutionCount()).as("requêtes exécutées (état du compte, #29, + tension)").isEqualTo(2);
        assertThat(statistiques.getEntityLoadCount()).as("entités chargées").isZero();
    }

    @Test
    @DisplayName("quartier inconnu 404, quartier_id mal formé ou absent 400, sans jeton 403")
    void refus() throws Exception {
        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", UUID.randomUUID().toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("Quartier introuvable"));
        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", "angre")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Valeur invalide pour « quartier_id »"));
        mvc.perform(get("/api/v1/pricing/surge")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Paramètre « quartier_id » manquant"));
        mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", quartier.toString()))
            .andExpect(status().isForbidden());
    }

    private ResultActions lire(Acteur acteur) throws Exception {
        return mvc.perform(get("/api/v1/pricing/surge").param("quartier_id", quartier.toString())
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private UUID creerDemande(UUID prestataireId) throws Exception {
        String corps = """
            {"prestataireId": %s, "categorie": "PLOMBERIE", "titre": "Fuite sous l'évier",
             "latitude": %s, "longitude": %s}
            """.formatted(prestataireId == null ? "null" : "\"" + prestataireId + "\"", LATITUDE + 0.001, longitude);
        String reponse = mvc.perform(post("/api/v1/demandes")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content(corps))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        JsonNode demande = json.readTree(reponse);
        return UUID.fromString(demande.get("id").asText());
    }

    private void reculer(UUID demande, LocalDateTime creeeLe) {
        assertThat(jdbc.update("UPDATE demandes SET created_at = ? WHERE id = ?", Timestamp.valueOf(creeeLe), demande))
            .isEqualTo(1);
    }

    private Acteur acteur(UserRole role, UUID quartierId) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, quartier_id) VALUES (?, ?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name(), quartierId);
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private record Acteur(UUID id, String jeton) {
    }
}
