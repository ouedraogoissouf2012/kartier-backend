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
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Rétention des cohortes (#17) sur l'application complète : vrais jetons, filtre de sécurité, contrôleur, use case,
 * adapter, vue {@code activites_utilisateurs}, PostgreSQL migré par Flyway. L'horloge du contexte est l'horloge réelle
 * avancée à volonté ({@link HorlogeDecalable}) : un jalon devient observable sans attendre trois mois. Le coût en requêtes
 * SQL est mesuré par les statistiques de Hibernate.
 *
 * <p>Les inscrits des autres classes de test le sont à l'heure réelle de la base. Ceux de cette classe le sont en 2001, 2002
 * et 2003 (jeux posés en SQL, une année et donc une plage, clé du cache, par test), ou 45 jours avant l'heure réelle
 * (parcours par l'API) : un mois où personne d'autre ne s'inscrit. Deux tests avancent l'horloge (le cache, le parcours) ;
 * les autres en tiennent compte (mois en cours lu sur l'horloge).
 */
@SpringBootTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureMockMvc
class CohortesParcoursIT extends AvecPostgresReel {

    private static final String URL = "/api/v1/admin/analytics/cohorts";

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

    @Test
    @DisplayName("parcours par l'API : chaque action entre dans la vue ; inscrits il y a 45 jours, actifs à J60 ; mesuré quand l'horloge "
        + "rend le jalon observable")
    void parcoursParLApi() throws Exception {
        Inscrit client = inscrire("CLIENT");
        Inscrit prestataire = inscrire("PRESTATAIRE");
        Inscrit inactif = inscrire("CLIENT");
        Acteur admin = acteur(UserRole.ADMIN, true);

        UUID demande = creerDemande(client, prestataire.id());
        UUID devis = proposerDevis(prestataire, demande);
        envoyer(put("/api/v1/devis/{id}/accepter", devis), client, null).andExpect(status().isOk());
        String conversation = lire(envoyer(post("/api/v1/chat/conversations")
            .param("prestataireId", prestataire.id().toString()).param("demandeId", demande.toString()), client, null)
            .andExpect(status().isOk())).get("id").asText();
        envoyer(post("/api/v1/chat/messages"), prestataire,
            "{\"conversationId\": \"" + conversation + "\", \"contenu\": \"J'arrive demain\"}").andExpect(status().isCreated());
        envoyer(post("/api/v1/services"), prestataire, "{\"categorie\": \"PLOMBERIE\", \"titre\": \"Dépannage\"}")
            .andExpect(status().isCreated());
        changerStatut(demande, prestataire, "EN_COURS");
        changerStatut(demande, prestataire, "TERMINEE");
        envoyer(post("/api/v1/demandes/{id}/review", demande), client, "{\"note\": 5}").andExpect(status().isCreated());

        // Les actions faites par l'API entrent dans la vue, au nom de leur auteur ; un changement de statut n'y entre pas.
        assertThat(natures(client.id())).containsExactly("DEMANDE_CREEE", "DEVIS_REPONDU", "EVALUATION_DONNEE");
        assertThat(natures(prestataire.id())).containsExactly("DEVIS_PROPOSE", "MESSAGE_ENVOYE", "SERVICE_PUBLIE");
        assertThat(natures(inactif.id())).isEmpty();

        // Inscrits il y a 45 jours : leurs actions d'aujourd'hui tombent dans [J+30, J+60[.
        jdbc.update("UPDATE users SET created_at = created_at - INTERVAL '45 days' WHERE id IN (?, ?, ?)",
            client.id(), prestataire.id(), inactif.id());
        LocalDateTime inscription = jdbc.queryForObject("SELECT created_at FROM users WHERE id = ?", Timestamp.class, client.id())
            .toLocalDateTime();
        YearMonth mois = YearMonth.from(inscription);

        // J60 de ce mois devient observable au plus tard 91 jours après l'inscription : on avance l'horloge de 120 jours.
        horloge.avancer(Duration.ofDays(120));
        JsonNode cohortes = lire(cohortes(admin, mois, mois).andExpect(status().isOk()));

        assertThat(cohortes.get("cohortes")).hasSize(1);
        JsonNode cohorte = cohortes.get("cohortes").get(0);
        assertThat(cohorte.get("mois").asText()).isEqualTo(mois.toString());
        assertThat(segment(cohorte.get("clients"))).isEqualTo("2:MESUREE/0/0.0,MESUREE/1/50.0,MESUREE/0/0.0");
        assertThat(segment(cohorte.get("prestataires"))).isEqualTo("1:MESUREE/0/0.0,MESUREE/1/100.0,MESUREE/0/0.0");
        assertThat(segment(cohorte.get("ensemble"))).isEqualTo("3:MESUREE/0/0.0,MESUREE/2/66.7,MESUREE/0/0.0");
    }

    @Test
    @DisplayName("jeu cohérent en 2001 : inscrits par rôle (désactivés compris, administrateurs exclus), taux par jalon, mois vides")
    void jeuCoherent() throws Exception {
        Acteur admin = acteur(UserRole.ADMIN, true);
        LocalDateTime janvier = LocalDateTime.of(2001, 1, 10, 9, 0, 0, 250_000_000);
        UUID partenaire = acteur(UserRole.PRESTATAIRE, true).id();
        // Janvier : quatre clients, un prestataire, un administrateur.
        UUID actifJ30 = inscritEn(UserRole.CLIENT, true, janvier);
        demandeEnBase(actifJ30, partenaire, janvier.plusDays(1));
        UUID fidele = inscritEn(UserRole.CLIENT, true, janvier.plusHours(1));
        for (int jour : new int[] {2, 35, 75}) {
            demandeEnBase(fidele, partenaire, janvier.plusHours(1).plusDays(jour));
        }
        inscritEn(UserRole.CLIENT, true, janvier.plusDays(3));
        UUID desactive = inscritEn(UserRole.CLIENT, false, janvier.plusDays(5));
        demandeEnBase(desactive, partenaire, janvier.plusDays(5).plusDays(40));
        UUID prestataire = inscritEn(UserRole.PRESTATAIRE, true, janvier.plusDays(6));
        jdbc.update("INSERT INTO services_offerts (prestataire_id, categorie, titre, created_at) VALUES (?, 'MENAGE', 'Ménage', ?)",
            prestataire, Timestamp.valueOf(janvier.plusDays(6).plusDays(70)));
        UUID autreAdmin = inscritEn(UserRole.ADMIN, true, janvier.plusDays(7));
        demandeEnBase(autreAdmin, partenaire, janvier.plusDays(8));
        // Février : un client inactif. Mars : personne.
        inscritEn(UserRole.CLIENT, true, LocalDateTime.of(2001, 2, 14, 12, 0));

        JsonNode reponse = lire(cohortes(admin, YearMonth.of(2001, 1), YearMonth.of(2001, 3)).andExpect(status().isOk()));

        assertThat(reponse.get("depuis").asText()).isEqualTo("2001-01");
        assertThat(reponse.get("jusqua").asText()).isEqualTo("2001-03");
        assertThat(reponse.get("regles").toString()).isEqualTo("{\"fenetreActiviteJours\":30,\"jalons\":["
            + "{\"jalon\":\"J30\",\"debutJours\":0,\"finJours\":30},{\"jalon\":\"J60\",\"debutJours\":30,\"finJours\":60},"
            + "{\"jalon\":\"J90\",\"debutJours\":60,\"finJours\":90}]}");
        JsonNode cohortes = reponse.get("cohortes");
        assertThat(cohortes).hasSize(3);
        assertThat(segment(cohortes.get(0).get("clients"))).isEqualTo("4:MESUREE/2/50.0,MESUREE/2/50.0,MESUREE/1/25.0");
        assertThat(segment(cohortes.get(0).get("prestataires"))).isEqualTo("1:MESUREE/0/0.0,MESUREE/0/0.0,MESUREE/1/100.0");
        assertThat(segment(cohortes.get(0).get("ensemble"))).isEqualTo("5:MESUREE/2/40.0,MESUREE/2/40.0,MESUREE/2/40.0");
        assertThat(cohortes.get(0).get("ensemble").get("retention").get(0).toString()).isEqualTo(
            "{\"jalon\":\"J30\",\"statut\":\"MESUREE\",\"observableLe\":\"2001-03-03T00:00:00\",\"actifs\":2,\"taux\":40.0}");
        assertThat(segment(cohortes.get(1).get("clients"))).isEqualTo("1:MESUREE/0/0.0,MESUREE/0/0.0,MESUREE/0/0.0");
        assertThat(segment(cohortes.get(1).get("prestataires")))
            .isEqualTo("0:SANS_INSCRIT/null/null,SANS_INSCRIT/null/null,SANS_INSCRIT/null/null");
        assertThat(cohortes.get(2).get("mois").asText()).isEqualTo("2001-03");
        assertThat(segment(cohortes.get(2).get("ensemble")))
            .isEqualTo("0:SANS_INSCRIT/null/null,SANS_INSCRIT/null/null,SANS_INSCRIT/null/null");
    }

    @Test
    @DisplayName("sans paramètre : les 12 derniers mois de l'horloge injectée ; le mois en cours n'est jamais mesuré")
    void parDefaut() throws Exception {
        Acteur admin = acteur(UserRole.ADMIN, true);
        YearMonth moisCourant = YearMonth.now(horloge);

        JsonNode reponse = lire(envoyer(get(URL), admin).andExpect(status().isOk()));

        assertThat(reponse.get("jusqua").asText()).isEqualTo(moisCourant.toString());
        assertThat(reponse.get("depuis").asText()).isEqualTo(moisCourant.minusMonths(11).toString());
        assertThat(reponse.get("cohortes")).hasSize(12);
        JsonNode dernier = reponse.get("cohortes").get(11);
        assertThat(dernier.get("mois").asText()).isEqualTo(moisCourant.toString());
        for (String segment : List.of("ensemble", "clients", "prestataires")) {
            for (JsonNode retention : dernier.get(segment).get("retention")) {
                assertThat(retention.get("statut").asText()).isEqualTo("EN_COURS");
                assertThat(retention.get("taux").isNull()).isTrue();
                assertThat(retention.get("actifs").isNull()).isTrue();
            }
        }
        LocalDateTime calculeLe = LocalDateTime.parse(reponse.get("calculeLe").asText());
        assertThat(calculeLe).isBetween(LocalDateTime.now(horloge).minusMinutes(1), LocalDateTime.now(horloge));
    }

    @Test
    @DisplayName("un calcul coûte deux requêtes (administrateur, relevé), quel que soit le nombre d'inscrits et d'interactions")
    void requetesConstantes() throws Exception {
        Acteur admin = acteur(UserRole.ADMIN, true);
        UUID partenaire = acteur(UserRole.PRESTATAIRE, true).id();
        for (int i = 0; i < 40; i++) {
            LocalDateTime inscription = LocalDateTime.of(2002, 1 + i % 12, 1 + i % 28, 8, 0);
            UUID client = inscritEn(i % 5 == 0 ? UserRole.PRESTATAIRE : UserRole.CLIENT, true, inscription);
            for (int k = 0; k < i % 4; k++) {
                demandeEnBase(client, partenaire, inscription.plusDays(10L + 25L * k));
            }
        }
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistiques.clear();
        JsonNode reponse = lire(cohortes(admin, YearMonth.of(2002, 1), YearMonth.of(2002, 12)).andExpect(status().isOk()));

        assertThat(reponse.get("cohortes")).hasSize(12);
        long inscrits = 0;
        for (JsonNode cohorte : reponse.get("cohortes")) {
            inscrits += cohorte.get("ensemble").get("inscrits").asLong();
        }
        assertThat(inscrits).isEqualTo(40);
        assertThat(statistiques.getPrepareStatementCount()).as("instructions préparées (vérification de session (#29) + administrateur + relevé)").isEqualTo(3);
        assertThat(statistiques.getQueryExecutionCount()).as("requêtes exécutées (état du compte, #29, + le relevé)").isEqualTo(2);
        assertThat(statistiques.getEntityLoadCount()).as("entités chargées (l'administrateur)").isEqualTo(1);
    }

    @Test
    @DisplayName("cache : une plage sert le même calcul pendant une heure de l'horloge injectée, puis recalcule ; une lecture servie "
        + "coûte une requête (l'administrateur)")
    void cacheDUneHeure() throws Exception {
        Acteur admin = acteur(UserRole.ADMIN, true);
        inscritEn(UserRole.CLIENT, true, LocalDateTime.of(2003, 1, 10, 9, 0));
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistiques.clear();
        JsonNode premiere = lire(cohortes(admin, YearMonth.of(2003, 1), YearMonth.of(2003, 2)).andExpect(status().isOk()));
        String calculeLe = premiere.get("calculeLe").asText();
        assertThat(premiere.get("cohortes").get(0).get("ensemble").get("inscrits").asLong()).isEqualTo(1);
        assertThat(LocalDateTime.parse(premiere.get("valableJusqua").asText())).isEqualTo(LocalDateTime.parse(calculeLe).plusHours(1));
        assertThat(statistiques.getPrepareStatementCount()).as("calcul : vérification de session (#29) + administrateur + relevé").isEqualTo(3);

        inscritEn(UserRole.CLIENT, true, LocalDateTime.of(2003, 1, 20, 9, 0));
        statistiques.clear();
        JsonNode servie = lire(cohortes(admin, YearMonth.of(2003, 1), YearMonth.of(2003, 2)).andExpect(status().isOk()));
        assertThat(servie.get("calculeLe").asText()).isEqualTo(calculeLe);
        assertThat(servie.get("cohortes").get(0).get("ensemble").get("inscrits").asLong()).as("calcul servi tel quel").isEqualTo(1);
        assertThat(statistiques.getPrepareStatementCount()).as("lecture servie : vérification de session (#29) + administrateur").isEqualTo(2);

        JsonNode janvier = lire(cohortes(admin, YearMonth.of(2003, 1), YearMonth.of(2003, 1)).andExpect(status().isOk()));
        assertThat(janvier.get("cohortes").get(0).get("ensemble").get("inscrits").asLong()).as("autre plage : sa propre entrée")
            .isEqualTo(2);

        horloge.avancer(Duration.ofMinutes(59));
        assertThat(lire(cohortes(admin, YearMonth.of(2003, 1), YearMonth.of(2003, 2))).get("calculeLe").asText()).isEqualTo(calculeLe);

        horloge.avancer(Duration.ofMinutes(1));
        statistiques.clear();
        JsonNode recalculee = lire(cohortes(admin, YearMonth.of(2003, 1), YearMonth.of(2003, 2)).andExpect(status().isOk()));
        assertThat(LocalDateTime.parse(recalculee.get("calculeLe").asText())).isAfterOrEqualTo(LocalDateTime.parse(calculeLe).plusHours(1));
        assertThat(recalculee.get("cohortes").get(0).get("ensemble").get("inscrits").asLong()).isEqualTo(2);
        assertThat(statistiques.getPrepareStatementCount()).as("recalcul : vérification de session (#29) + administrateur + relevé").isEqualTo(3);
    }

    @Test
    @DisplayName("client, prestataire, sans jeton : 403 ; administrateur désactivé en base : 403 ; mois ou plage invalides : 400")
    void refus() throws Exception {
        Acteur admin = acteur(UserRole.ADMIN, true);
        envoyer(get(URL), acteur(UserRole.CLIENT, true)).andExpect(status().isForbidden());
        envoyer(get(URL), acteur(UserRole.PRESTATAIRE, true)).andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isForbidden());
        // Administrateur désactivé : son jeton est refusé dès le filtre depuis #29.
        envoyer(get(URL), acteur(UserRole.ADMIN, false)).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("COMPTE_DESACTIVE"));

        YearMonth moisCourant = YearMonth.now(horloge);
        envoyer(get(URL).param("depuis", "2026-1"), admin).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Mois invalide pour « depuis » : format attendu AAAA-MM (par exemple 2026-01)"));
        cohortes(admin, null, moisCourant.plusMonths(1)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("« jusqua » ne peut pas dépasser le mois en cours"));
        cohortes(admin, moisCourant.minusMonths(24), moisCourant).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Au plus 24 mois de cohortes par requête"));
        cohortes(admin, YearMonth.of(2001, 5), YearMonth.of(2001, 4)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("« depuis » ne peut pas suivre « jusqua »"));
        cohortes(admin, YearMonth.of(1999, 12), YearMonth.of(2000, 1)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Aucune cohorte avant 2000-01"));
    }

    /** « inscrits:statut/actifs/taux,… » d'un segment, jalon par jalon. */
    private static String segment(JsonNode segment) {
        StringBuilder texte = new StringBuilder(segment.get("inscrits").asText()).append(':');
        for (JsonNode retention : segment.get("retention")) {
            if (texte.charAt(texte.length() - 1) != ':') {
                texte.append(',');
            }
            texte.append(retention.get("statut").asText()).append('/').append(retention.get("actifs").asText())
                .append('/').append(retention.get("taux").asText());
        }
        return texte.toString();
    }

    private List<String> natures(UUID utilisateur) {
        return jdbc.queryForList("SELECT nature FROM activites_utilisateurs WHERE utilisateur_id = ? ORDER BY nature",
            String.class, utilisateur);
    }

    private ResultActions cohortes(Acteur admin, YearMonth depuis, YearMonth jusqua) throws Exception {
        MockHttpServletRequestBuilder requete = get(URL);
        if (depuis != null) {
            requete.param("depuis", depuis.toString());
        }
        if (jusqua != null) {
            requete.param("jusqua", jusqua.toString());
        }
        return envoyer(requete, admin);
    }

    private ResultActions envoyer(MockHttpServletRequestBuilder requete, Acteur acteur) throws Exception {
        return mvc.perform(requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions envoyer(MockHttpServletRequestBuilder requete, Inscrit inscrit, String corps) throws Exception {
        requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + inscrit.jeton());
        if (corps != null) {
            requete.contentType(MediaType.APPLICATION_JSON).content(corps);
        }
        return mvc.perform(requete);
    }

    private JsonNode lire(ResultActions resultat) throws Exception {
        return json.readTree(resultat.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private Inscrit inscrire(String role) throws Exception {
        String email = "cohorte-" + UUID.randomUUID() + "@example.test";
        JsonNode reponse = lire(mvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\": \"Inscrit " + role + "\", \"email\": \"" + email + "\", \"password\": \"motdepasse-17\", "
                    + "\"role\": \"" + role + "\"}"))
            .andExpect(status().isCreated()));
        return new Inscrit(UUID.fromString(reponse.get("userId").asText()), reponse.get("token").asText());
    }

    private UUID creerDemande(Inscrit client, UUID prestataireId) throws Exception {
        JsonNode demande = lire(envoyer(post("/api/v1/demandes"), client,
            "{\"prestataireId\": \"" + prestataireId + "\", \"categorie\": \"PLOMBERIE\", \"titre\": \"Fuite sous l'évier\"}")
            .andExpect(status().isCreated()));
        return UUID.fromString(demande.get("id").asText());
    }

    private UUID proposerDevis(Inscrit prestataire, UUID demande) throws Exception {
        JsonNode devis = lire(envoyer(post("/api/v1/demandes/{id}/devis", demande), prestataire,
            "{\"montantXof\": 25000, \"description\": \"Remplacement du siphon\"}").andExpect(status().isCreated()));
        return UUID.fromString(devis.get("id").asText());
    }

    private void changerStatut(UUID demande, Inscrit acteur, String statut) throws Exception {
        envoyer(put("/api/v1/demandes/{id}/statut", demande), acteur, "{\"statut\": \"" + statut + "\"}")
            .andExpect(status().isOk());
    }

    private UUID inscritEn(UserRole role, boolean actif, LocalDateTime inscription) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif, created_at, updated_at) "
                + "VALUES (?, ?, ?, '!aucune-connexion', ?, ?, ?, ?)",
            id, "Inscrit " + role, id + "@example.test", role.name(), actif, Timestamp.valueOf(inscription),
            Timestamp.valueOf(inscription));
        return id;
    }

    private void demandeEnBase(UUID client, UUID prestataire, LocalDateTime creeeLe) {
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at) "
                + "VALUES (?, ?, ?, 'PLOMBERIE', 'Intervention', 'OUVERTE', ?, ?)",
            UUID.randomUUID(), client, prestataire, Timestamp.valueOf(creeeLe), Timestamp.valueOf(creeeLe));
    }

    /** Compte posé en base à l'heure réelle, avec un jeton signé par l'application. */
    private Acteur acteur(UserRole role, boolean actif) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name(), actif);
        return new Acteur(id, jetons.generateToken(User.builder().id(id).email(email).role(role).build()));
    }

    private record Acteur(UUID id, String jeton) {
    }

    private record Inscrit(UUID id, String jeton) {
    }
}
