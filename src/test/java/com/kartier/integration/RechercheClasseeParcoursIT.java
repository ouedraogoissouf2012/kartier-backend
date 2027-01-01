package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.fake.HorlogeDeTest;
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
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Recherche classée (#13) sur l'application complète : vrai jeton JWT, filtre de sécurité, contrôleur, use case,
 * adapters JPA, PostgreSQL migré par Flyway. Profils contrastés, scores calculés à la main, cohérence avec le Trust
 * Score publié (litiges compris), et nombre de requêtes SQL d'une recherche mesuré par les statistiques d'Hibernate :
 * constant, indépendant du nombre de résultats.
 *
 * <p>Chaque test place ses quartiers sur un méridien, à k km d'un centre tiré au hasard ({@code k / 6371} radian) :
 * la distance publiée vaut k km aux arrondis près, et la base partagée des {@code *IT} n'interfère pas.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
class RechercheClasseeParcoursIT extends AvecPostgresReel {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 9, 0);
    private static final double UN_KM = Math.toDegrees(1.0 / 6371.0);

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    @TestConfiguration
    static class HorlogeReglable {
        @Bean
        @Primary
        HorlogeDeTest horlogeDeTest() {
            return new HorlogeDeTest(MAINTENANT);
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private ObjectMapper json;

    private double latitude;
    private double longitude;
    private UUID client;
    private String jetonClient;

    @BeforeEach
    void centreEtClient() {
        ThreadLocalRandom hasard = ThreadLocalRandom.current();
        latitude = -60 + hasard.nextDouble() * 30;
        longitude = -170 + hasard.nextDouble() * 340;
        client = utilisateur(UserRole.CLIENT, null, false);
        jetonClient = jeton(client, UserRole.CLIENT);
    }

    @Test
    @DisplayName("profils contrastés : excellent à 2 km 66,0 ; proche mal noté 64,0 ; déjà employé 62,6 ; nouveau 60,5 ; chargé 59,7")
    void profilsContrastes() throws Exception {
        // Loin mais excellent : 2 km (35 × 0,6 = 21) ; notes 5, 5, 5, vérifié : trust 100 (25) ; libre (20). 66,0.
        // Une note de 1 pas encore révélée (#7) ne compte pas.
        UUID excellent = prestataire(2, true);
        historique(excellent, 5, 3);
        noteSur(demande(utilisateur(UserRole.CLIENT, null, false), excellent, "TERMINEE"), null, excellent, 1, MAINTENANT.plusHours(5));
        // Proche mais mal noté : au point même (35) ; notes 1, 1, 1, non vérifié : trust 100 × 25 / 70 → 36 (9) ; libre. 64,0.
        // Le client l'a employé une fois et noté 2 (note cachée) : collaboration écartée, et sa note n'entre pas dans le trust.
        UUID procheMalNote = prestataire(0, false);
        historique(procheMalNote, 1, 3);
        noteSur(demande(client, procheMalNote, "TERMINEE"), client, procheMalNote, 2, MAINTENANT.plusDays(2));
        // Déjà employé deux fois par ce client : 4 km (7) ; notes 4, 4, 4, vérifié : trust 89 (22,25) ; libre (20) ;
        // 2 collaborations (20 × 2/3). 62,583 → 62,6.
        UUID connu = prestataire(4, true);
        noteSur(demande(client, connu, "TERMINEE"), client, connu, 4, MAINTENANT.minusDays(1));
        noteSur(demande(client, connu, "TERMINEE"), client, connu, 4, MAINTENANT.minusDays(1));
        historique(connu, 4, 1);
        // Nouveau : 1 km (28) ; trust non calculé, neutre (12,5) ; libre (20). 60,5.
        UUID nouveau = prestataire(1, true);
        // Chargé : 1 km (28) ; trust 100 (25) ; 2 demandes en cours (20 / 3). 59,667 → 59,7.
        UUID charge = prestataire(1, true);
        historique(charge, 5, 3);
        demande(utilisateur(UserRole.CLIENT, null, false), charge, "EN_COURS");
        demande(utilisateur(UserRole.CLIENT, null, false), charge, "EN_COURS");
        List<UUID> attendus = List.of(service(excellent), service(procheMalNote), service(connu), service(nouveau), service(charge));

        JsonNode resultats = rechercher(5.0);

        assertThat(resultats).hasSize(5);
        assertThat(ids(resultats)).containsExactlyElementsOf(attendus);
        assertThat(scores(resultats)).containsExactly(
            new BigDecimal("66.0"), new BigDecimal("64.0"), new BigDecimal("62.6"), new BigDecimal("60.5"), new BigDecimal("59.7"));
        JsonNode connuDetail = resultats.get(2).get("detailMatching");
        assertThat(connuDetail.get("trustScore").asInt()).isEqualTo(89);
        assertThat(connuDetail.get("collaborations").asLong()).isEqualTo(2);
        assertThat(connuDetail.get("metriques").get(3).get("valeur").decimalValue()).isEqualByComparingTo("66.7");
        assertThat(resultats.get(1).get("detailMatching").get("collaborations").asLong()).isZero();
        assertThat(resultats.get(1).get("detailMatching").get("trustScore").asInt()).isEqualTo(36);
        assertThat(resultats.get(1).get("distanceKm").asDouble()).isEqualTo(0.0);
        assertThat(resultats.get(3).get("detailMatching").get("trustScore").isNull()).isTrue();
        assertThat(resultats.get(3).get("detailMatching").get("metriques").get(1).get("statut").asText()).isEqualTo("NEUTRE");
        assertThat(resultats.get(4).get("detailMatching").get("demandesEnCours").asLong()).isEqualTo(2);
        assertThat(resultats.get(0).get("prestataireNom").asText()).isEqualTo("Prestataire " + excellent);
        assertThat(resultats.get(0).get("prestataireVerifie").asBoolean()).isTrue();
        assertThat(resultats.get(0).get("disponible").asBoolean()).isTrue();
        assertThat(resultats.get(0).get("categorie").asText()).isEqualTo("PLOMBERIE");
    }

    @Test
    @DisplayName("le Trust Score de la recherche est celui de GET /prestataires/{id}/trust-score, litiges (#9) compris, pour chaque résultat")
    void memeTrustScoreQueLaLectureUnitaire() throws Exception {
        UUID admin = utilisateur(UserRole.ADMIN, null, false);
        // Notes 4 × 4, 8 terminées sur 9 clôturées, vérifié, litiges 3/4 (3 propres au délai écoulé, 1 perdu) : 83.
        UUID a = prestataire(1, true);
        historique(a, 4, 4);
        demande(utilisateur(UserRole.CLIENT, null, false), a, "ANNULEE");
        for (int i = 0; i < 3; i++) {
            demande(utilisateur(UserRole.CLIENT, null, false), a, "TERMINEE", MAINTENANT.minusDays(10));
        }
        UUID perdue = demande(utilisateur(UserRole.CLIENT, null, false), a, "TERMINEE", MAINTENANT.minusDays(10));
        litigePerdu(perdue, admin);
        // Notes 2 × 5, 8 terminées, non vérifié, 3 prestations propres au délai écoulé : 56.
        UUID b = prestataire(2, false);
        historique(b, 2, 5);
        for (int i = 0; i < 3; i++) {
            demande(utilisateur(UserRole.CLIENT, null, false), b, "TERMINEE", MAINTENANT.minusDays(10));
        }
        service(a);
        service(b);

        JsonNode resultats = rechercher(5.0);

        assertThat(resultats).hasSize(2);
        assertThat(resultats.findValues("trustScore")).extracting(JsonNode::asInt).containsExactlyInAnyOrder(83, 56);
        for (JsonNode resultat : resultats) {
            String prestataire = resultat.get("prestataireId").asText();
            JsonNode trust = json.readTree(mvc.perform(get("/api/v1/prestataires/{id}/trust-score", prestataire)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonClient))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
            assertThat(resultat.get("detailMatching").get("trustScore").asInt()).isEqualTo(trust.get("score").asInt());
        }
    }

    @Test
    @DisplayName("nombre de requêtes SQL constant : 5 pour 3 résultats comme pour 30, quel que soit l'historique de chacun, plus "
        + "la vérification de session (#29)")
    void nombreDeRequetesConstant() throws Exception {
        for (int i = 0; i < 3; i++) {
            UUID prestataire = prestataire(0.5 * i, true);
            historique(prestataire, 1 + i, 3);
            service(prestataire);
        }
        long pourTrois = requetesDUneRecherche(3);

        for (int i = 3; i < 30; i++) {
            UUID prestataire = prestataire(0.1 * i, i % 2 == 0);
            historique(prestataire, 1 + i % 5, i % 4);
            if (i % 3 == 0) {
                demande(client, prestataire, "TERMINEE");
            }
            service(prestataire);
        }
        long pourTrente = requetesDUneRecherche(30);

        assertThat(pourTrois).as("vérification de session (#29) + 5 requêtes de recherche").isEqualTo(6);
        assertThat(pourTrente).as("vérification de session (#29) + 5 requêtes de recherche").isEqualTo(6);
    }

    @Test
    @DisplayName("aucun candidat : une seule requête de recherche, plus la vérification de session (#29)")
    void aucunCandidat() throws Exception {
        assertThat(requetesDUneRecherche(0)).as("vérification de session (#29) + recherche").isEqualTo(2);
    }

    @Test
    @DisplayName("coordonnées hors bornes ou rayon non fini : 400 ; sans jeton : 403")
    void entreesInvalides() throws Exception {
        mvc.perform(get("/api/v1/services/search").param("lat", "91").param("lon", "0")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonClient))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Latitude invalide : un nombre compris entre -90 et 90 est attendu"));
        mvc.perform(get("/api/v1/services/search").param("lat", "5").param("lon", "-4").param("rayon", "Infinity")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonClient))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message")
                .value("Rayon de recherche invalide : un nombre de kilomètres supérieur à 0 et d'au plus 50 est attendu"));
        mvc.perform(get("/api/v1/services/search").param("lat", "5").param("lon", "-4"))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("rayon de 50 km : le prestataire à 49,9 km est trouvé ; au-delà de 50 km ou nul : 400 RAYON_RECHERCHE_INVALIDE (#33)")
    void rayonMaximal() throws Exception {
        UUID loin = service(prestataire(49.9, false));

        assertThat(ids(rechercher(50.0))).contains(loin);
        for (String rayon : List.of("50.000001", "0", "-5")) {
            mvc.perform(get("/api/v1/services/search").param("lat", String.valueOf(latitude))
                    .param("lon", String.valueOf(longitude)).param("rayon", rayon)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonClient))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RAYON_RECHERCHE_INVALIDE"));
        }
    }

    private long requetesDUneRecherche(int resultatsAttendus) throws Exception {
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistiques.clear();
        JsonNode resultats = rechercher(5.0);
        long requetes = statistiques.getPrepareStatementCount();
        assertThat(resultats).hasSize(resultatsAttendus);
        return requetes;
    }

    private JsonNode rechercher(double rayon) throws Exception {
        ResultActions reponse = mvc.perform(get("/api/v1/services/search")
                .param("lat", String.valueOf(latitude))
                .param("lon", String.valueOf(longitude))
                .param("rayon", String.valueOf(rayon))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonClient))
            .andExpect(status().isOk());
        return json.readTree(reponse.andReturn().getResponse().getContentAsString());
    }

    private static List<UUID> ids(JsonNode resultats) {
        List<UUID> ids = new ArrayList<>();
        resultats.forEach(r -> ids.add(UUID.fromString(r.get("id").asText())));
        return ids;
    }

    private static List<BigDecimal> scores(JsonNode resultats) {
        List<BigDecimal> scores = new ArrayList<>();
        resultats.forEach(r -> scores.add(r.get("scoreMatching").decimalValue()));
        return scores;
    }

    /** Prestataire dont le quartier est à {@code km} kilomètres au nord du centre. */
    private UUID prestataire(double km, boolean verifie) {
        UUID quartier = UUID.randomUUID();
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude) VALUES (?, ?, 'Test', ?, ?)",
            quartier, "Quartier " + quartier, latitude + km * UN_KM, longitude);
        return utilisateur(UserRole.PRESTATAIRE, quartier, verifie);
    }

    private UUID utilisateur(UserRole role, UUID quartier, boolean verifie) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role, quartier_id, verifie) VALUES (?, ?, ?, ?, ?, ?, ?)",
            id, (role == UserRole.PRESTATAIRE ? "Prestataire " : "Client ") + id, id + "@example.test", "!aucune-connexion",
            role.name(), quartier, verifie);
        return id;
    }

    private String jeton(UUID id, UserRole role) {
        return jetons.generateToken(User.builder().id(id).email(id + "@example.test").role(role).build());
    }

    private UUID service(UUID prestataire) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO services_offerts (id, prestataire_id, categorie, titre, disponible) VALUES (?, ?, 'PLOMBERIE', ?, TRUE)",
            id, prestataire, "Plomberie " + id);
        return id;
    }

    /** {@code nombre} demandes terminées, chacune d'un nouveau client qui a noté {@code note}, note révélée la veille. */
    private void historique(UUID prestataire, int note, int nombre) {
        for (int i = 0; i < nombre; i++) {
            UUID autre = utilisateur(UserRole.CLIENT, null, false);
            noteSur(demande(autre, prestataire, "TERMINEE"), autre, prestataire, note, MAINTENANT.minusDays(1));
        }
    }

    private UUID demande(UUID clientId, UUID prestataire, String statut) {
        return demande(clientId, prestataire, statut, MAINTENANT.minusDays(3));
    }

    /** Demande mise à jour (close, si elle est terminée) à {@code majLe}. */
    private UUID demande(UUID clientId, UUID prestataire, String statut, LocalDateTime majLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at) "
            + "VALUES (?, ?, ?, 'PLOMBERIE', 'Fuite', ?, ?, ?)", id, clientId, prestataire, statut, majLe.minusDays(3), majLe);
        return id;
    }

    /** Litige du client de la demande, tranché en sa faveur (le prestataire perd tout). */
    private void litigePerdu(UUID demande, UUID admin) {
        jdbc.update("""
            INSERT INTO disputes (demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le,
                                  mediation_le, mediation_demandee_par, clos_le,
                                  en_faveur_de, part_prestataire_pourcent, motivation, decide_par)
            SELECT d.id, d.client_id, 'CLIENT', 'PRESTATION_NON_CONFORME', 'Le chauffe-eau fuit toujours.', 'RESOLVED', ?,
                   ?, 'DEFENDEUR', ?, 'CLIENT', 0, 'Décision motivée par les pièces du dossier.', ?
            FROM demandes d WHERE d.id = ?
            """, MAINTENANT.minusDays(9), MAINTENANT.minusDays(8), MAINTENANT.minusDays(7), admin, demande);
    }

    /** Note de {@code evaluateur} (par défaut : le client de la demande) à {@code evalue}. */
    private void noteSur(UUID demande, UUID evaluateur, UUID evalue, int note, LocalDateTime revelation) {
        UUID auteur = evaluateur != null ? evaluateur
            : jdbc.queryForObject("SELECT client_id FROM demandes WHERE id = ?", UUID.class, demande);
        jdbc.update("INSERT INTO evaluations (demande_id, evaluateur_id, evalue_id, note, created_at, revealed_at) "
            + "VALUES (?, ?, ?, ?, ?, ?)", demande, auteur, evalue, note, MAINTENANT.minusDays(2), revelation);
    }
}
