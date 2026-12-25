package com.kartier.integration;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.port.in.SubmitEvaluationUseCase;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.StatutRevue;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.VueRevue;
import com.kartier.support.AvecPostgresReel;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Revue en double aveugle (#7) sur l'application complète : vrais jetons JWT, filtre de sécurité, contrôleurs, use
 * cases, adapters JPA, PostgreSQL migré par Flyway. L'horloge du contexte est remplacée par une horloge réglable :
 * l'écoulement des 72 h se joue sans attendre ni réécrire les dates en base.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RevueDoubleAveugleParcoursIT extends AvecPostgresReel {

    private static final LocalDateTime CLOTURE = LocalDateTime.of(2026, 12, 20, 10, 0);
    private static final LocalDateTime ECHEANCE = CLOTURE.plusHours(72);
    private static final String COMMENTAIRE_DU_CLIENT = "Travail bâclé, fuite revenue le soir même";

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    /** Remplace l'horloge de {@code HorlogeConfig} pour ce contexte : même type, désignée prioritaire. */
    @TestConfiguration
    static class HorlogeReglable {
        @Bean
        @Primary
        HorlogeDeTest horlogeDeTest() {
            return new HorlogeDeTest(CLOTURE);
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private HorlogeDeTest horloge;

    @Autowired
    private SubmitEvaluationUseCase submitEvaluationUseCase;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Acteur client;
    private Acteur prestataire;
    private Acteur tiers;
    private UUID demande;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        tiers = acteur(UserRole.CLIENT);
        demande = demande("TERMINEE");
        horloge.regler(CLOTURE.plusHours(1));
    }

    @Test
    @DisplayName("les deux notent : la première reste cachée partout, la seconde révèle les deux et prévient la première partie")
    void lesDeuxNotent() throws Exception {
        noter(client, demande, 1, COMMENTAIRE_DU_CLIENT)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
            .andExpect(jsonPath("$.role").value("CLIENT"))
            .andExpect(jsonPath("$.echeance").value("2026-12-23T10:00:00"))
            .andExpect(jsonPath("$.noteDonnee.note").value(1))
            .andExpect(jsonPath("$.noteRecue").value(nullValue()));

        consulter(prestataire, demande)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("A_NOTER"))
            .andExpect(jsonPath("$.noteRecue").value(nullValue()))
            .andExpect(content().string(not(containsString(COMMENTAIRE_DU_CLIENT))));
        assertRienDeVisiblePour(prestataire);

        horloge.regler(CLOTURE.plusHours(2));
        noter(prestataire, demande, 4, "Client accueillant")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.statut").value("REVELEE"))
            .andExpect(jsonPath("$.noteRecue.note").value(1))
            .andExpect(jsonPath("$.noteRecue.commentaire").value(COMMENTAIRE_DU_CLIENT))
            .andExpect(jsonPath("$.noteRecue.reveleeLe").value("2026-12-20T12:00:00"));

        consulter(client, demande)
            .andExpect(jsonPath("$.statut").value("REVELEE"))
            .andExpect(jsonPath("$.noteRecue.note").value(4));
        profil(prestataire)
            .andExpect(jsonPath("$.nbEvaluations").value(1))
            .andExpect(jsonPath("$.noteMoyenne").value(1.0))
            .andExpect(jsonPath("$.evaluations[0].commentaire").value(COMMENTAIRE_DU_CLIENT));
        trustScore(prestataire).andExpect(jsonPath("$.metriques[0].observations").value(1));
        assertThat(datesDeRevelation(demande)).containsOnly(CLOTURE.plusHours(2));
        assertThat(notificationsDe(client)).containsExactly("Évaluations révélées");
        assertThat(notificationsDe(prestataire)).isEmpty();
    }

    @Test
    @DisplayName("client seul : sa note est révélée à l'échéance exactement ; ensuite le prestataire ne peut plus noter")
    void clientSeulPuisEcheance() throws Exception {
        noter(client, demande, 2, COMMENTAIRE_DU_CLIENT).andExpect(status().isCreated());

        horloge.regler(ECHEANCE.minusSeconds(1));
        assertRienDeVisiblePour(prestataire);
        consulter(prestataire, demande).andExpect(jsonPath("$.noteRecue").value(nullValue()));

        horloge.regler(ECHEANCE);
        profil(prestataire).andExpect(jsonPath("$.nbEvaluations").value(1)).andExpect(jsonPath("$.noteMoyenne").value(2.0));
        trustScore(prestataire).andExpect(jsonPath("$.metriques[0].observations").value(1));
        consulter(prestataire, demande)
            .andExpect(jsonPath("$.statut").value("REVELEE"))
            .andExpect(jsonPath("$.noteRecue.note").value(2));
        consulter(client, demande).andExpect(jsonPath("$.statut").value("CLOSE"));

        noter(prestataire, demande, 1, "représailles")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Le délai d'évaluation de cette demande est écoulé"));
        assertThat(nombreDEvaluations(demande)).isEqualTo(1);
    }

    @Test
    @DisplayName("refus : tiers 403, demande non terminée 409, double note 409, demande inconnue 404 ; rien de plus n'est écrit")
    void refus() throws Exception {
        UUID enCours = demande("EN_COURS");

        noter(tiers, demande, 1, "faux avis").andExpect(status().isForbidden());
        consulter(tiers, demande).andExpect(status().isForbidden());
        noter(client, enCours, 5, null)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("La demande n'est pas terminée : elle ne peut pas encore être évaluée"));
        noter(client, demande, 5, null).andExpect(status().isCreated());
        noter(client, demande, 1, "je change d'avis")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Vous avez déjà évalué cette demande"));
        noter(client, UUID.randomUUID(), 5, null).andExpect(status().isNotFound());

        assertThat(nombreDEvaluations(demande)).isEqualTo(1);
        assertThat(nombreDEvaluations(enCours)).isZero();
    }

    @Test
    @DisplayName("ancienne route POST /api/v1/users/evaluations : 410, rien n'est écrit")
    void ancienneRoute() throws Exception {
        mvc.perform(post("/api/v1/users/evaluations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"evalueId\":\"" + prestataire.id() + "\",\"note\":1}"))
            .andExpect(status().isGone());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM evaluations WHERE evaluateur_id = ?", Integer.class, client.id())).isZero();
    }

    @Test
    @DisplayName("concurrence réelle : la note du prestataire, envoyée pendant celle du client, attend le verrou puis révèle les deux")
    void notesSimultanees() throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        CountDownLatch premiereEcrite = new CountDownLatch(1);
        CountDownLatch validerLaPremiere = new CountDownLatch(1);
        ExecutorService fils = Executors.newFixedThreadPool(2);
        try {
            Future<VueRevue> duClient = fils.submit(() -> transaction.execute(statut -> {
                VueRevue vue = submitEvaluationUseCase.execute(new SubmitEvaluationUseCase.Command(demande, client.id(), 3, null));
                premiereEcrite.countDown();
                attendre(validerLaPremiere);
                return vue;
            }));
            assertThat(premiereEcrite.await(30, SECONDS)).isTrue();
            Future<VueRevue> duPrestataire = fils.submit(() ->
                submitEvaluationUseCase.execute(new SubmitEvaluationUseCase.Command(demande, prestataire.id(), 5, null)));
            attendreUneTransactionBloqueeSurUnVerrou();
            validerLaPremiere.countDown();

            assertThat(duClient.get(30, SECONDS).statut()).isEqualTo(StatutRevue.EN_ATTENTE);
            assertThat(duPrestataire.get(30, SECONDS).statut()).isEqualTo(StatutRevue.REVELEE);
        } finally {
            validerLaPremiere.countDown();
            fils.shutdownNow();
        }
        assertThat(datesDeRevelation(demande)).hasSize(2).containsOnly(CLOTURE.plusHours(1));
    }

    private void assertRienDeVisiblePour(Acteur evalue) throws Exception {
        profil(evalue)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nbEvaluations").value(0))
            .andExpect(jsonPath("$.noteMoyenne").value(nullValue()))
            .andExpect(jsonPath("$.evaluations").isEmpty())
            .andExpect(content().string(not(containsString(COMMENTAIRE_DU_CLIENT))));
        trustScore(evalue).andExpect(jsonPath("$.metriques[0].observations").value(0));
    }

    private ResultActions noter(Acteur acteur, UUID demandeId, int note, String commentaire) throws Exception {
        String corps = commentaire == null
            ? "{\"note\":" + note + "}"
            : "{\"note\":" + note + ",\"commentaire\":\"" + commentaire + "\"}";
        return mvc.perform(post("/api/v1/demandes/{id}/review", demandeId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON)
            .content(corps));
    }

    private ResultActions consulter(Acteur acteur, UUID demandeId) throws Exception {
        return mvc.perform(get("/api/v1/demandes/{id}/review", demandeId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    /** Profil public, lu par un tiers. */
    private ResultActions profil(Acteur evalue) throws Exception {
        return mvc.perform(get("/api/v1/users/{id}/profile", evalue.id())
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tiers.jeton()));
    }

    private ResultActions trustScore(Acteur evalue) throws Exception {
        return mvc.perform(get("/api/v1/prestataires/{id}/trust-score", evalue.id())
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tiers.jeton()));
    }

    private List<LocalDateTime> datesDeRevelation(UUID demandeId) {
        return jdbc.queryForList("SELECT revealed_at FROM evaluations WHERE demande_id = ?", Timestamp.class, demandeId)
            .stream().map(Timestamp::toLocalDateTime).toList();
    }

    private int nombreDEvaluations(UUID demandeId) {
        Integer nombre = jdbc.queryForObject("SELECT count(*) FROM evaluations WHERE demande_id = ?", Integer.class, demandeId);
        return nombre == null ? 0 : nombre;
    }

    private List<String> notificationsDe(Acteur acteur) {
        return jdbc.queryForList("SELECT titre FROM notifications WHERE user_id = ? ORDER BY created_at, titre",
            String.class, acteur.id());
    }

    private void attendreUneTransactionBloqueeSurUnVerrou() throws InterruptedException {
        long limite = System.nanoTime() + SECONDS.toNanos(30);
        while (System.nanoTime() < limite) {
            Integer bloquees = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                + "WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class);
            if (bloquees != null && bloquees > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("la seconde soumission n'a jamais attendu de verrou : le test ne prouverait rien");
    }

    private static void attendre(CountDownLatch signal) {
        try {
            if (!signal.await(30, SECONDS)) {
                throw new IllegalStateException("signal non reçu dans le délai");
            }
        } catch (InterruptedException interruption) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interruption);
        }
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    /** Demande du client au prestataire, dont la dernière mise à jour (la clôture, si TERMINEE) est {@link #CLOTURE}. */
    private UUID demande(String statut) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            id, client.id(), prestataire.id(), "PLOMBERIE", "Fuite sous l'évier", statut, CLOTURE);
        return id;
    }

    private record Acteur(UUID id, String jeton) {
    }
}
