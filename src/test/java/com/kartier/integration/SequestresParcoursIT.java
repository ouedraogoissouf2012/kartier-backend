package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.fake.RecordingReglementSequestre;
import com.kartier.application.port.in.EnregistrerEncaissementUseCase;
import com.kartier.application.port.in.LibererSequestreUseCase;
import com.kartier.application.port.in.OuvrirLitigeUseCase;
import com.kartier.application.port.in.RegulariserSequestreUseCase;
import com.kartier.application.port.in.TransmettreReglementUseCase;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.application.port.out.ReglementSequestrePort;
import com.kartier.bootstrap.planification.PlanificationSequestres;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.litige.MotifLitige;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutSequestre;
import com.kartier.infrastructure.paiement.ReglementSequestreNonConfigure;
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
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours du séquestre (#5) sur l'application complète : vrais jetons JWT, filtre de sécurité, contrôleurs, use cases,
 * horloge du contexte, adapters JPA, PostgreSQL migré par Flyway (V23), litiges (#9) et notifications in-app. Le
 * prestataire de paiement (#4) n'existant pas, son rôle est joué par les use cases qu'il appellera (encaissement) et par
 * un substitut du port de règlement ; les délais sont franchis en reculant la clôture des demandes en base.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SequestresParcoursIT extends AvecPostgresReel {

    private static final String DESCRIPTION = "Le chauffe-eau fuit toujours depuis l'intervention de lundi.";
    private static final String MOTIVATION = "Photos à l'appui : la fuite persiste, intervention partiellement conforme.";

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    /** Substitut du futur adapter du prestataire de paiement (#4), prioritaire sur l'adapter « non configuré ». */
    @TestConfiguration
    static class PrestataireDePaiementDeTest {
        @Bean
        @Primary
        RecordingReglementSequestre prestataireDePaiementDeTest() {
            return new RecordingReglementSequestre();
        }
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
    private ApplicationContext contexte;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EnregistrerEncaissementUseCase encaisser;

    @Autowired
    private RegulariserSequestreUseCase regulariser;

    @Autowired
    private LibererSequestreUseCase liberer;

    @Autowired
    private OuvrirLitigeUseCase ouvrirLitige;

    @Autowired
    private TransmettreReglementUseCase transmettre;

    @Autowired
    private RecordingReglementSequestre prestataireDePaiement;

    private Acteur client;
    private Acteur prestataire;
    private Acteur intrus;
    private Acteur admin;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        intrus = acteur(UserRole.CLIENT);
        admin = acteur(UserRole.ADMIN);
        prestataireDePaiement.repondre(new ReglementSequestrePort.Indisponible("prestataire de paiement de test indisponible"));
    }

    @Test
    @DisplayName("devis accepté → en attente de paiement → encaissé → prestation terminée → libéré par le client → règlement transmis")
    void liberationParLeClient() throws Exception {
        UUID demande = demandeAcceptee();

        consulter(client, demande).andExpect(status().isNotFound());
        accepterUnDevis(demande, 25_000);
        UUID sequestre = idDe(consulter(client, demande)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("PENDING"))
            .andExpect(jsonPath("$.montantXof").value(25000))
            .andExpect(jsonPath("$.encaisseLe").doesNotExist())
            .andExpect(jsonPath("$.liberationAutomatiqueLe").doesNotExist()));
        consulter(prestataire, demande).andExpect(status().isOk());
        consulter(intrus, demande).andExpect(status().isForbidden());
        consulter(client, UUID.randomUUID()).andExpect(status().isForbidden());
        libererHttp(client, demande).andExpect(status().isConflict());

        // Rôle du prestataire de paiement (#4) : montant contrôlé, confirmation rejouée sans effet.
        assertThatThrownBy(() -> encaisser.execute(new EnregistrerEncaissementUseCase.Command(sequestre, "FLW-" + sequestre, 24_999)))
            .isInstanceOf(ConflitSequestreException.class);
        Sequestre detenu = encaisser.execute(new EnregistrerEncaissementUseCase.Command(sequestre, "FLW-" + sequestre, 25_000));
        assertThat(encaisser.execute(new EnregistrerEncaissementUseCase.Command(sequestre, "FLW-" + sequestre, 25_000)))
            .usingRecursiveComparison().isEqualTo(detenu);
        consulter(client, demande).andExpect(jsonPath("$.statut").value("HELD"));

        libererHttp(client, demande).andExpect(status().isConflict());
        changerStatut(prestataire, demande, "TERMINEE");
        consulter(client, demande).andExpect(jsonPath("$.liberationAutomatiqueLe").exists());
        libererHttp(prestataire, demande).andExpect(status().isForbidden());
        libererHttp(intrus, demande).andExpect(status().isForbidden());
        libererHttp(client, demande)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("RELEASED"))
            .andExpect(jsonPath("$.motifCloture").value("CONFIRMATION_CLIENT"))
            .andExpect(jsonPath("$.partPrestataireXof").value(25000))
            .andExpect(jsonPath("$.partClientXof").value(0))
            .andExpect(jsonPath("$.reglement").value("A_TRANSMETTRE"));
        libererHttp(client, demande).andExpect(status().isConflict());

        // Prestataire de paiement indisponible : rien n'est noté transmis.
        assertThat(transmettre.execute(sequestre).issue()).isEqualTo(TransmettreReglementUseCase.Issue.INDISPONIBLE);
        consulter(client, demande).andExpect(jsonPath("$.reglement").value("A_TRANSMETTRE"));
        prestataireDePaiement.repondre(new ReglementSequestrePort.Transmis("FLW-TRF-" + sequestre));
        assertThat(transmettre.execute(sequestre).issue()).isEqualTo(TransmettreReglementUseCase.Issue.TRANSMIS);
        assertThat(transmettre.execute(sequestre).issue()).isEqualTo(TransmettreReglementUseCase.Issue.DEJA_TRANSMIS);
        consulter(prestataire, demande)
            .andExpect(jsonPath("$.reglement").value("TRANSMIS"))
            .andExpect(jsonPath("$.reglementTransmisLe").exists());
        assertThat(prestataireDePaiement.ordres()).hasSize(2).allSatisfy(ordre -> {
            assertThat(ordre.sequestreId()).isEqualTo(sequestre);
            assertThat(ordre.prestataireId()).isEqualTo(prestataire.id());
            assertThat(ordre.partPrestataireXof()).isEqualTo(25_000);
            assertThat(ordre.referenceEncaissement()).isEqualTo("FLW-" + sequestre);
        });

        assertThat(notificationsDe(prestataire)).contains("Paiement sécurisé", "Fonds libérés");
        assertThat(notificationsDe(client)).contains("Paiement reçu").doesNotContain("Paiement libéré");
    }

    @Test
    @DisplayName("libération automatique : rien avant 7 jours après la clôture, tout au prestataire ensuite, une seule fois")
    void liberationAutomatique() throws Exception {
        UUID demande = demandeAcceptee();
        accepterUnDevis(demande, 18_000);
        UUID sequestre = sequestreDe(demande);
        encaisser.execute(new EnregistrerEncaissementUseCase.Command(sequestre, "FLW-" + sequestre, 18_000));
        changerStatut(prestataire, demande, "TERMINEE");

        assertThat(regulariser.execute(sequestre)).isEmpty();
        reculerLaCloture(demande, Duration.ofDays(7).minusMinutes(1));
        assertThat(regulariser.execute(sequestre)).isEmpty();
        reculerLaCloture(demande, Duration.ofMinutes(2));
        assertThat(regulariser.execute(sequestre)).get().extracting(Sequestre::getStatut).isEqualTo(StatutSequestre.RELEASED);
        assertThat(regulariser.execute(sequestre)).isEmpty();

        consulter(client, demande)
            .andExpect(jsonPath("$.statut").value("RELEASED"))
            .andExpect(jsonPath("$.motifCloture").value("LIBERATION_AUTOMATIQUE"))
            .andExpect(jsonPath("$.partPrestataireXof").value(18000));
        assertThat(notificationsDe(client)).contains("Paiement libéré");
        assertThat(notificationsDe(prestataire)).containsOnlyOnce("Fonds libérés");
    }

    @Test
    @DisplayName("litige : fonds gelés pendant le signalement, la médiation et au-delà du délai ; la décision partagée est appliquée")
    void litigeGeleLesFondsPuisDecision() throws Exception {
        UUID demande = demandeAcceptee();
        accepterUnDevis(demande, 25_000);
        UUID sequestre = sequestreDe(demande);
        encaisser.execute(new EnregistrerEncaissementUseCase.Command(sequestre, "FLW-" + sequestre, 25_000));
        changerStatut(prestataire, demande, "TERMINEE");

        String litige = idTexteDe(mvc.perform(post("/api/v1/disputes")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"demandeId\": \"" + demande + "\", \"motif\": \"PRESTATION_NON_CONFORME\", \"description\": \""
                    + DESCRIPTION + "\"}"))
            .andExpect(status().isCreated()));
        reculerLaCloture(demande, Duration.ofDays(30));
        consulter(client, demande)
            .andExpect(jsonPath("$.etatLitige").value("BLOQUE"))
            .andExpect(jsonPath("$.liberationAutomatiqueLe").doesNotExist());
        libererHttp(client, demande).andExpect(status().isConflict());
        assertThat(regulariser.execute(sequestre)).isEmpty();

        mvc.perform(put("/api/v1/disputes/{id}/escalate", litige).header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton()))
            .andExpect(status().isOk());
        assertThat(regulariser.execute(sequestre)).isEmpty();
        mvc.perform(put("/api/v1/admin/disputes/{id}/resolve", litige)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enFaveurDe\": \"PARTAGE\", \"partPrestatairePourcent\": 40, \"motivation\": \"" + MOTIVATION + "\"}"))
            .andExpect(status().isOk());
        consulter(client, demande).andExpect(jsonPath("$.etatLitige").value("DECISION_A_APPLIQUER"));
        libererHttp(client, demande).andExpect(status().isConflict());

        assertThat(regulariser.execute(sequestre)).get().extracting(Sequestre::getStatut).isEqualTo(StatutSequestre.SPLIT);
        consulter(prestataire, demande)
            .andExpect(jsonPath("$.statut").value("SPLIT"))
            .andExpect(jsonPath("$.motifCloture").value("DECISION_LITIGE"))
            .andExpect(jsonPath("$.partPrestataireXof").value(10000))
            .andExpect(jsonPath("$.partClientXof").value(15000));
        assertThat(jdbc.queryForObject("SELECT litige_id FROM transactions WHERE id = ?", UUID.class, sequestre))
            .isEqualTo(UUID.fromString(litige));
        assertThat(notificationsDe(client)).contains("Remboursement");
        assertThat(notificationsDe(prestataire)).contains("Fonds libérés");
    }

    @Test
    @DisplayName("demande annulée : séquestre annulé sans paiement ; un paiement reçu ensuite est aussitôt à rembourser")
    void annulation() throws Exception {
        UUID demande = demandeOuverte();
        accepterUnDevis(demande, 12_000);
        UUID sequestre = sequestreDe(demande);
        changerStatut(client, demande, "ANNULEE");

        assertThat(regulariser.execute(sequestre)).get().extracting(Sequestre::getStatut).isEqualTo(StatutSequestre.CANCELLED);
        consulter(client, demande).andExpect(jsonPath("$.statut").value("CANCELLED"))
            .andExpect(jsonPath("$.motifCloture").value("DEMANDE_ANNULEE"))
            .andExpect(jsonPath("$.partClientXof").doesNotExist());

        Sequestre rembourse = encaisser.execute(new EnregistrerEncaissementUseCase.Command(sequestre, "FLW-" + sequestre, 12_000));
        assertThat(rembourse.getStatut()).isEqualTo(StatutSequestre.REFUNDED);
        consulter(client, demande).andExpect(jsonPath("$.partClientXof").value(12000))
            .andExpect(jsonPath("$.reglement").value("A_TRANSMETTRE"));
        assertThat(notificationsDe(client)).containsOnlyOnce("Remboursement");
    }

    @Test
    @DisplayName("fonds détenus sur une demande annulée : remboursement intégral par la tâche planifiée")
    void remboursementApresAnnulation() throws Exception {
        UUID demande = demandeOuverte();
        accepterUnDevis(demande, 9_000);
        UUID sequestre = sequestreDe(demande);
        encaisser.execute(new EnregistrerEncaissementUseCase.Command(sequestre, "FLW-" + sequestre, 9_000));
        changerStatut(client, demande, "ANNULEE");

        assertThat(regulariser.execute(sequestre)).get().extracting(Sequestre::getStatut).isEqualTo(StatutSequestre.REFUNDED);
        consulter(client, demande)
            .andExpect(jsonPath("$.motifCloture").value("DEMANDE_ANNULEE"))
            .andExpect(jsonPath("$.partPrestataireXof").value(0))
            .andExpect(jsonPath("$.partClientXof").value(9000));
    }

    @Test
    @DisplayName("concurrence réelle : deux régularisations simultanées, la seconde attend le verrou de la demande et ne règle rien")
    void regularisationsConcurrentes() throws Exception {
        UUID demande = demandeAcceptee();
        accepterUnDevis(demande, 25_000);
        UUID sequestre = sequestreDe(demande);
        encaisser.execute(new EnregistrerEncaissementUseCase.Command(sequestre, "FLW-" + sequestre, 25_000));
        changerStatut(prestataire, demande, "TERMINEE");
        reculerLaCloture(demande, Duration.ofDays(8));
        AtomicReference<Optional<Sequestre>> seconde = new AtomicReference<>();

        Throwable echecDeLaSeconde = new TransactionsConcurrentes(new TransactionTemplate(transactionManager), jdbc).jouer(
            () -> regulariser.execute(sequestre),
            () -> {
                seconde.set(regulariser.execute(sequestre));
                return seconde.get();
            });

        assertThat(echecDeLaSeconde).isNull();
        assertThat(seconde.get()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT statut FROM transactions WHERE id = ?", String.class, sequestre)).isEqualTo("RELEASED");
        assertThat(notificationsDe(prestataire)).containsOnlyOnce("Fonds libérés");
    }

    @Test
    @DisplayName("concurrence réelle : un litige ouvert pendant la libération par le client la fait échouer (409), les fonds restent gelés")
    void litigeOuvertPendantLaLiberation() throws Exception {
        UUID demande = demandeAcceptee();
        accepterUnDevis(demande, 25_000);
        UUID sequestre = sequestreDe(demande);
        encaisser.execute(new EnregistrerEncaissementUseCase.Command(sequestre, "FLW-" + sequestre, 25_000));
        changerStatut(prestataire, demande, "TERMINEE");

        Throwable echecDeLaSeconde = new TransactionsConcurrentes(new TransactionTemplate(transactionManager), jdbc).jouer(
            () -> ouvrirLitige.execute(new OuvrirLitigeUseCase.Command(demande, prestataire.id(), MotifLitige.NON_PAIEMENT,
                DESCRIPTION)),
            () -> liberer.execute(new LibererSequestreUseCase.Command(demande, client.id())));

        assertThat(echecDeLaSeconde).isInstanceOf(ConflitSequestreException.class)
            .extracting("motif").isEqualTo(ConflitSequestreException.Motif.LITIGE_EN_COURS);
        assertThat(jdbc.queryForObject("SELECT statut FROM transactions WHERE id = ?", String.class, sequestre)).isEqualTo("HELD");
    }

    @Test
    @DisplayName("l'application démarre sans prestataire de paiement : l'adapter « non configuré » existe, les tâches sont planifiées (5 min, jamais pendant les tests)")
    void sansPrestataireDePaiementEtPlanifie() throws NoSuchMethodException {
        assertThat(contexte.getBeansOfType(ReglementSequestrePort.class).values())
            .hasAtLeastOneElementOfType(ReglementSequestreNonConfigure.class);

        for (String nom : List.of("regulariser", "transmettreReglements")) {
            Method methode = PlanificationSequestres.class.getMethod(nom);
            List<ScheduledTask> taches = contexte.getBeansOfType(ScheduledTaskHolder.class).values().stream()
                .flatMap(planificateur -> planificateur.getScheduledTasks().stream())
                .filter(tache -> tache.getTask().getRunnable() instanceof ScheduledMethodRunnable runnable
                    && runnable.getMethod().equals(methode))
                .toList();
            assertThat(taches).as("tâche planifiée PlanificationSequestres.%s enregistrée", nom).hasSize(1);
            assertThat(taches.get(0).getTask()).isInstanceOfSatisfying(FixedDelayTask.class, tache -> {
                assertThat(tache.getIntervalDuration()).as("intervalle de application.yml").isEqualTo(Duration.ofMinutes(5));
                assertThat(tache.getInitialDelayDuration()).as("délai initial des tests").isEqualTo(Duration.ofDays(1));
            });
        }
    }

    // --- Outils -----------------------------------------------------------------------------------------------

    private void accepterUnDevis(UUID demande, long montant) throws Exception {
        UUID devis = idDe(mvc.perform(post("/api/v1/demandes/{id}/devis", demande)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"montantXof\": " + montant + ", \"description\": \"Remplacement du chauffe-eau\"}"))
            .andExpect(status().isCreated()));
        mvc.perform(put("/api/v1/devis/{id}/accepter", devis).header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(status().isOk());
    }

    private ResultActions consulter(Acteur acteur, UUID demande) throws Exception {
        return mvc.perform(get("/api/v1/demandes/{id}/sequestre", demande)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions libererHttp(Acteur acteur, UUID demande) throws Exception {
        return mvc.perform(put("/api/v1/demandes/{id}/sequestre/liberer", demande)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private void changerStatut(Acteur acteur, UUID demande, String statut) throws Exception {
        mvc.perform(put("/api/v1/demandes/{id}/statut", demande)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\": \"" + statut + "\"}"))
            .andExpect(status().isOk());
    }

    /** Recule la clôture (dernière mise à jour) de la demande, comme si le temps avait passé. */
    private void reculerLaCloture(UUID demande, Duration duree) {
        jdbc.update("UPDATE demandes SET updated_at = updated_at - make_interval(secs => ?), created_at = created_at - make_interval(secs => ?) WHERE id = ?",
            duree.toSeconds(), duree.toSeconds(), demande);
    }

    private UUID sequestreDe(UUID demande) {
        return jdbc.queryForObject("SELECT id FROM transactions WHERE demande_id = ?", UUID.class, demande);
    }

    private UUID idDe(ResultActions resultat) throws Exception {
        return UUID.fromString(idTexteDe(resultat));
    }

    private String idTexteDe(ResultActions resultat) throws Exception {
        JsonNode corps = json.readTree(resultat.andReturn().getResponse().getContentAsString());
        return corps.get("id").asText();
    }

    private List<String> notificationsDe(Acteur acteur) {
        return jdbc.queryForList("SELECT titre FROM notifications WHERE user_id = ? ORDER BY created_at, titre",
            String.class, acteur.id());
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, ?, ?, true)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    /** Demande du client, acceptée par le prestataire (EN_COURS). */
    private UUID demandeAcceptee() {
        return demande("EN_COURS");
    }

    /** Demande du client, pas encore acceptée (OUVERTE). */
    private UUID demandeOuverte() {
        return demande("OUVERTE");
    }

    private UUID demande(String statut) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut)
            VALUES (?, ?, ?, 'PLOMBERIE', 'Chauffe-eau qui fuit', ?)
            """, id, client.id(), prestataire.id(), statut);
        return id;
    }

    private record Acteur(UUID id, String jeton) {
    }
}
