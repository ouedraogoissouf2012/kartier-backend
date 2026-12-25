package com.kartier.integration;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.port.in.PublierPositionUseCase;
import com.kartier.application.port.in.PurgerPositionsExpireesUseCase;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.bootstrap.planification.PurgePositionsSuivi;
import com.kartier.domain.exception.ConflitSuiviException;
import com.kartier.domain.exception.TransitionStatutInvalideException;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.TransactionsConcurrentes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.support.ScheduledMethodRunnable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.Method;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle de vie d'une position de suivi (#11) sur l'application complète : vrais jetons, filtre de sécurité,
 * contrôleurs, use cases, adapter JPA, PostgreSQL migré par Flyway (V18). Ce qui est prouvé ici : la conservation de
 * 4 h (en lecture, puis par la purge planifiée), l'effacement immédiat à la clôture de la demande — y compris quand
 * une publication et la clôture sont réellement concurrentes —, et les refus, sans rien écrire.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SuiviPositionParcoursIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 25, 9, 0);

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
            return new HorlogeDeTest(T0);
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
    private PurgerPositionsExpireesUseCase purger;

    @Autowired
    private PublierPositionUseCase publierPosition;

    @Autowired
    private UpdateDemandeStatutUseCase updateDemandeStatut;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ApplicationContext contexte;

    private Acteur client;
    private Acteur prestataire;
    private Acteur tiers;
    private UUID demande;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        tiers = acteur(UserRole.PRESTATAIRE);
        demande = demande("EN_COURS");
        horloge.regler(T0);
    }

    @Test
    @DisplayName("4 h de conservation : lisible jusqu'à 4 h moins une seconde, invisible à 4 h, puis effacée par la purge")
    void expirationPuisPurge() throws Exception {
        publier(prestataire, demande, 5.3364, -4.0267).andExpect(status().isCreated());
        UUID autre = demande("EN_COURS");
        horloge.regler(T0.plusHours(3));
        publier(prestataire, autre, 5.30, -4.00).andExpect(status().isCreated());

        horloge.regler(T0.plusHours(4).minusSeconds(1));
        lire(client, demande).andExpect(status().isOk())
            .andExpect(jsonPath("$.latitude").value(5.3364))
            .andExpect(jsonPath("$.recueLe").value("2026-12-25T09:00:00"));

        horloge.regler(T0.plusHours(4));
        lire(client, demande).andExpect(status().isNoContent()).andExpect(content().string(""));
        assertThat(receptions(demande)).as("pas encore purgée, mais déjà invisible").hasSize(1);

        assertThat(purger.execute()).isGreaterThanOrEqualTo(1);
        assertThat(receptions(demande)).isEmpty();
        assertThat(receptions(autre)).containsExactly(T0.plusHours(3));
        lire(client, autre).andExpect(status().isOk());
    }

    @Test
    @DisplayName("la purge est planifiée dans l'application réelle : toutes les 5 minutes, jamais pendant les tests")
    void purgePlanifiee() throws NoSuchMethodException {
        Method purge = PurgePositionsSuivi.class.getMethod("purger");
        // Lus dans le contexte plutôt qu'injectés : sans planification, ce test échoue seul, avec un message clair.
        List<ScheduledTask> taches = contexte.getBeansOfType(ScheduledTaskHolder.class).values().stream()
            .flatMap(planificateur -> planificateur.getScheduledTasks().stream())
            .filter(tache -> tache.getTask().getRunnable() instanceof ScheduledMethodRunnable methode
                && methode.getMethod().equals(purge))
            .toList();

        assertThat(taches).as("tâche planifiée PurgePositionsSuivi.purger enregistrée").hasSize(1);
        assertThat(taches.get(0).getTask()).isInstanceOfSatisfying(FixedDelayTask.class, tache -> {
            assertThat(tache.getIntervalDuration()).as("intervalle de application.yml").isEqualTo(Duration.ofMinutes(5));
            assertThat(tache.getInitialDelayDuration()).as("délai initial des tests : jamais pendant un test")
                .isEqualTo(Duration.ofDays(1));
        });
    }

    @Test
    @DisplayName("clôture de la demande : la position est effacée aussitôt, plus aucune n'est acceptée ni lisible")
    void clotureEffaceLaPosition() throws Exception {
        publier(prestataire, demande, 5.3364, -4.0267).andExpect(status().isCreated());
        assertThat(receptions(demande)).hasSize(1);

        mvc.perform(put("/api/v1/demandes/{id}/statut", demande)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\": \"TERMINEE\"}"))
            .andExpect(status().isOk());

        assertThat(receptions(demande)).as("effacée dans la transaction de clôture, sans attendre 4 h").isEmpty();
        horloge.regler(T0.plusMinutes(1));
        publier(prestataire, demande, 5.3364, -4.0267).andExpect(status().isConflict());
        lire(client, demande).andExpect(status().isNoContent());
        assertThat(receptions(demande)).isEmpty();
    }

    @Test
    @DisplayName("refus : tiers et client 403, demande inexistante 403, hors intervention 409, hors bornes 400 ; rien n'est écrit")
    void refus() throws Exception {
        UUID ouverte = demande("OUVERTE");
        UUID annulee = demande("ANNULEE");

        publier(tiers, demande, 5.3, -4.0).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Demande inaccessible"));
        publier(prestataire, UUID.randomUUID(), 5.3, -4.0).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Demande inaccessible"));
        publier(client, demande, 5.3, -4.0).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Seul le prestataire de la demande publie sa position"));
        publier(prestataire, ouverte, 5.3, -4.0).andExpect(status().isConflict());
        publier(prestataire, annulee, 5.3, -4.0).andExpect(status().isConflict());
        publier(prestataire, demande, 90.0001, -4.0).andExpect(status().isBadRequest());
        publier(prestataire, demande, 5.3, 180.0001).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/tracking/{id}/position", demande)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\": 5.3, \"longitude\": -4.0}"))
            .andExpect(status().isForbidden());

        lire(tiers, demande).andExpect(status().isForbidden());
        lire(prestataire, demande).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Seul le client de la demande suit la position du prestataire"));
        lire(client, UUID.randomUUID()).andExpect(status().isForbidden());
        lire(client, demande).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM positions_suivi WHERE demande_id IN (?, ?, ?)",
            Integer.class, demande, ouverte, annulee)).isZero();
    }

    @Test
    @DisplayName("une position au plus toutes les 2 s : 429 avec Retry-After, la précédente est gardée")
    void frequence() throws Exception {
        publier(prestataire, demande, 5.30, -4.00).andExpect(status().isCreated());

        horloge.regler(T0.plusNanos(500_000_000));
        publier(prestataire, demande, 5.31, -4.01)
            .andExpect(status().isTooManyRequests())
            .andExpect(header().string(HttpHeaders.RETRY_AFTER, "2"));
        lire(client, demande).andExpect(jsonPath("$.latitude").value(5.30));

        horloge.regler(T0.plusSeconds(2));
        publier(prestataire, demande, 5.32, -4.02).andExpect(status().isCreated());
        lire(client, demande).andExpect(jsonPath("$.latitude").value(5.32));
    }

    @Test
    @DisplayName("concurrence réelle : une clôture qui attend une publication en cours efface quand même la position")
    void clotureApresPublicationConcurrente() throws Exception {
        Throwable echec = concurrentes().jouer(
            () -> publierPosition.execute(new PublierPositionUseCase.Command(demande, prestataire.id(), 5.3364, -4.0267)),
            () -> updateDemandeStatut.execute(
                new UpdateDemandeStatutUseCase.Command(demande, prestataire.id(), StatutDemande.TERMINEE)));

        assertThat(echec).isNull();
        assertThat(statut(demande)).isEqualTo("TERMINEE");
        assertThat(receptions(demande)).as("aucune position ne survit à la clôture").isEmpty();
    }

    @Test
    @DisplayName("concurrence réelle : une publication qui attend une clôture en cours est refusée (409), rien n'est écrit")
    void publicationApresClotureConcurrente() throws Exception {
        Throwable echec = concurrentes().jouer(
            () -> updateDemandeStatut.execute(
                new UpdateDemandeStatutUseCase.Command(demande, prestataire.id(), StatutDemande.TERMINEE)),
            () -> publierPosition.execute(new PublierPositionUseCase.Command(demande, prestataire.id(), 5.3364, -4.0267)));

        assertThat(echec).isInstanceOf(ConflitSuiviException.class);
        assertThat(receptions(demande)).isEmpty();
    }

    @Test
    @DisplayName("verrou de la demande : un client qui annule pendant que le prestataire accepte voit l'acceptation (409) au lieu de l'écraser")
    void deuxChangementsDeStatutSimultanes() throws Exception {
        UUID ouverte = demande("OUVERTE");

        Throwable echec = concurrentes().jouer(
            () -> updateDemandeStatut.execute(
                new UpdateDemandeStatutUseCase.Command(ouverte, prestataire.id(), StatutDemande.EN_COURS)),
            () -> updateDemandeStatut.execute(
                new UpdateDemandeStatutUseCase.Command(ouverte, client.id(), StatutDemande.ANNULEE)));

        assertThat(echec).isInstanceOf(TransitionStatutInvalideException.class);
        assertThat(statut(ouverte)).isEqualTo("EN_COURS");
    }

    private TransactionsConcurrentes concurrentes() {
        return new TransactionsConcurrentes(new TransactionTemplate(transactionManager), jdbc);
    }

    private ResultActions publier(Acteur acteur, UUID demandeId, double latitude, double longitude) throws Exception {
        return mvc.perform(post("/api/v1/tracking/{id}/position", demandeId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"latitude\": " + latitude + ", \"longitude\": " + longitude + "}"));
    }

    private ResultActions lire(Acteur acteur, UUID demandeId) throws Exception {
        return mvc.perform(get("/api/v1/tracking/{id}/position", demandeId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private List<LocalDateTime> receptions(UUID demandeId) {
        return jdbc.queryForList("SELECT recue_le FROM positions_suivi WHERE demande_id = ?", Timestamp.class, demandeId)
            .stream().map(Timestamp::toLocalDateTime).toList();
    }

    private String statut(UUID demandeId) {
        return jdbc.queryForObject("SELECT statut FROM demandes WHERE id = ?", String.class, demandeId);
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private UUID demande(String statut) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) VALUES (?, ?, ?, ?, ?, ?)",
            id, client.id(), prestataire.id(), "PLOMBERIE", "Fuite sous l'évier", statut);
        return id;
    }

    private record Acteur(UUID id, String jeton) {
    }
}
