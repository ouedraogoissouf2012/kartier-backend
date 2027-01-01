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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Statistiques du prestataire connecté (#27) sur l'application complète : vrais jetons, filtre de sécurité,
 * {@code @PreAuthorize}, contrôleur, use case, adapter, PostgreSQL migré par Flyway. Demandes, réponses du prestataire,
 * annulations, devis et acceptations passent par l'API ; seule la date de réception d'une demande est reculée en base pour
 * la placer hors de la fenêtre. Avant #27, cet endpoint répondait 500 à chaque appel. L'horloge du contexte est l'horloge
 * réelle, avancée à volonté ({@link HorlogeDecalable}) : la fenêtre doit suivre l'horloge injectée. Le coût en requêtes SQL
 * est mesuré par les statistiques de Hibernate.
 */
@SpringBootTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureMockMvc
class StatistiquesPrestataireParcoursIT extends AvecPostgresReel {

    private static final String URL = "/api/v1/users/me/stats";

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

    private Acteur prestataire;
    private Acteur autrePrestataire;
    private Acteur client;
    private Acteur autreClient;

    @BeforeEach
    void donnees() {
        prestataire = acteur(UserRole.PRESTATAIRE);
        autrePrestataire = acteur(UserRole.PRESTATAIRE);
        client = acteur(UserRole.CLIENT);
        autreClient = acteur(UserRole.CLIENT);
    }

    @Test
    @DisplayName("parcours par l'API : chaque chiffre, pour tout l'historique et sur 30 jours ; une seule requête SQL de calcul (plus la vérification de session, #29)")
    void parcours() throws Exception {
        // En cours, devis de 30 000 accepté.
        UUID enCours = demande(client, prestataire);
        changerStatut(enCours, prestataire, "EN_COURS");
        accepter(proposer(enCours, 30_000));
        // Terminée, devis de 50 000 accepté avant l'acceptation de la demande.
        UUID termineeAvecDevis = demande(client, prestataire);
        accepter(proposer(termineeAvecDevis, 50_000));
        changerStatut(termineeAvecDevis, prestataire, "EN_COURS");
        changerStatut(termineeAvecDevis, prestataire, "TERMINEE");
        // Terminée sans devis.
        UUID termineeSansDevis = demande(autreClient, prestataire);
        changerStatut(termineeSansDevis, prestataire, "EN_COURS");
        changerStatut(termineeSansDevis, prestataire, "TERMINEE");
        // Refusée par le prestataire.
        changerStatut(demande(autreClient, prestataire), prestataire, "ANNULEE");
        // Annulée par le client après avoir accepté un devis de 20 000 : ce montant ne compte pas.
        UUID annuleeParLeClient = demande(client, prestataire);
        accepter(proposer(annuleeParLeClient, 20_000));
        changerStatut(annuleeParLeClient, client, "ANNULEE");
        // En attente, avec un devis seulement proposé : il ne compte pas.
        proposer(demande(autreClient, prestataire), 99_000);
        // Terminée, devis de 70 000, reçue il y a 40 jours : dans tout l'historique, hors des 30 derniers jours.
        UUID ancienne = demande(client, prestataire);
        accepter(proposer(ancienne, 70_000));
        changerStatut(ancienne, prestataire, "EN_COURS");
        changerStatut(ancienne, prestataire, "TERMINEE");
        jdbc.update("UPDATE demandes SET created_at = created_at - INTERVAL '40 days' WHERE id = ?", ancienne);
        // Jamais comptées : une demande d'un autre prestataire, une demande adressée à personne.
        changerStatut(demande(client, autrePrestataire), autrePrestataire, "EN_COURS");
        demande(client, null);

        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistiques.clear();
        JsonNode tout = lire(prestataire, null);
        assertThat(statistiques.getPrepareStatementCount()).as("vérification de session (#29) + une requête d'agrégation, aucune demande chargée").isEqualTo(2);

        assertThat(tout.get("periode").asText()).isEqualTo("tout");
        assertThat(tout.get("debut").isNull()).isTrue();
        assertThat(tout.get("totalDemandes").asLong()).isEqualTo(7);
        assertThat(tout.get("demandesEnAttente").asLong()).isEqualTo(1);
        assertThat(tout.get("demandesEnCours").asLong()).isEqualTo(1);
        assertThat(tout.get("demandesTerminees").asLong()).isEqualTo(3);
        assertThat(tout.get("demandesAnnulees").asLong()).isEqualTo(2);
        assertThat(tout.get("demandesAcceptees").asLong()).isEqualTo(4);
        assertThat(tout.get("tauxAcceptation").asInt()).as("4 / 6 = 66,7 %, arrondi vers le bas").isEqualTo(66);
        assertThat(tout.get("montantDevisAcceptesXof").asLong()).isEqualTo(150_000);

        JsonNode trenteJours = lire(prestataire, "30j");
        assertThat(trenteJours.get("periode").asText()).isEqualTo("30j");
        assertThat(trenteJours.get("totalDemandes").asLong()).isEqualTo(6);
        assertThat(trenteJours.get("demandesTerminees").asLong()).isEqualTo(2);
        assertThat(trenteJours.get("demandesAcceptees").asLong()).isEqualTo(3);
        assertThat(trenteJours.get("tauxAcceptation").asInt()).as("3 / 5").isEqualTo(60);
        assertThat(trenteJours.get("montantDevisAcceptesXof").asLong()).isEqualTo(80_000);

        JsonNode autre = lire(autrePrestataire, "tout");
        assertThat(autre.get("totalDemandes").asLong()).isEqualTo(1);
        assertThat(autre.get("demandesEnCours").asLong()).isEqualTo(1);
        assertThat(autre.get("tauxAcceptation").asInt()).isEqualTo(100);
        assertThat(autre.get("montantDevisAcceptesXof").asLong()).isZero();
    }

    @Test
    @DisplayName("la fenêtre suit l'horloge injectée : 35 jours plus tard, plus rien dans les 30 derniers jours, tout reste")
    void fenetreSurLHorlogeInjectee() throws Exception {
        changerStatut(demande(client, prestataire), prestataire, "EN_COURS");

        assertThat(lire(prestataire, "30j").get("totalDemandes").asLong()).isEqualTo(1);
        horloge.avancer(Duration.ofDays(35));
        try {
            JsonNode trenteJours = lire(prestataire, "30j");
            assertThat(trenteJours.get("totalDemandes").asLong()).isZero();
            assertThat(trenteJours.get("tauxAcceptation").isNull()).isTrue();
            assertThat(lire(prestataire, "tout").get("totalDemandes").asLong()).isEqualTo(1);
        } finally {
            horloge.avancer(Duration.ofDays(-35));
        }
    }

    @Test
    @DisplayName("nouveau prestataire : tout à zéro, taux null (et non 0 %)")
    void nouveauPrestataire() throws Exception {
        JsonNode stats = lire(prestataire, "7j");

        assertThat(stats.get("totalDemandes").asLong()).isZero();
        assertThat(stats.get("montantDevisAcceptesXof").asLong()).isZero();
        assertThat(stats.get("tauxAcceptation").isNull()).isTrue();
    }

    @Test
    @DisplayName("client, administrateur, sans jeton : 403 ; période inconnue : 400")
    void refus() throws Exception {
        stats(client, null).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Accès refusé"));
        stats(acteur(UserRole.ADMIN), null).andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isForbidden());
        stats(prestataire, "1an").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Période invalide : valeurs acceptées tout, 7j, 30j, 90j"));
    }

    private JsonNode lire(Acteur acteur, String periode) throws Exception {
        String corps = stats(acteur, periode).andExpect(status().isOk()).andReturn().getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(corps);
    }

    private ResultActions stats(Acteur acteur, String periode) throws Exception {
        MockHttpServletRequestBuilder requete = get(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton());
        if (periode != null) {
            requete = requete.param("periode", periode);
        }
        return mvc.perform(requete);
    }

    private UUID demande(Acteur auteur, Acteur prestataireVise) throws Exception {
        String corps = """
            {"prestataireId": %s, "categorie": "PLOMBERIE", "titre": "Chauffe-eau qui fuit"}
            """.formatted(prestataireVise == null ? "null" : "\"" + prestataireVise.id() + "\"");
        String reponse = mvc.perform(post("/api/v1/demandes")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + auteur.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content(corps))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(reponse).get("id").asText());
    }

    private void changerStatut(UUID demande, Acteur acteur, String statut) throws Exception {
        mvc.perform(put("/api/v1/demandes/{id}/statut", demande)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\": \"" + statut + "\"}"))
            .andExpect(status().isOk());
    }

    /** Devis proposé par le prestataire de la demande ; renvoie (demande, devis). */
    private Devis proposer(UUID demande, long montant) throws Exception {
        UUID prestataireId = jdbc.queryForObject("SELECT prestataire_id FROM demandes WHERE id = ?", UUID.class, demande);
        Acteur auteur = prestataireId.equals(prestataire.id()) ? prestataire : autrePrestataire;
        String reponse = mvc.perform(post("/api/v1/demandes/{id}/devis", demande)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + auteur.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"montantXof\": " + montant + ", \"description\": \"Remplacement du joint et de la vanne\"}"))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return new Devis(demande, UUID.fromString(json.readTree(reponse).get("id").asText()));
    }

    /** Acceptation du devis par le client de sa demande. */
    private void accepter(Devis devis) throws Exception {
        UUID clientId = jdbc.queryForObject("SELECT client_id FROM demandes WHERE id = ?", UUID.class, devis.demande());
        Acteur auteur = clientId.equals(client.id()) ? client : autreClient;
        mvc.perform(put("/api/v1/devis/{id}/accepter", devis.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + auteur.jeton()))
            .andExpect(status().isOk());
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, ?, ?, true)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private record Acteur(UUID id, String jeton) {
    }

    private record Devis(UUID demande, UUID id) {
    }
}
