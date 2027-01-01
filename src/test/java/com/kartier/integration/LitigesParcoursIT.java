package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.port.in.OuvrirLitigeUseCase;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.litige.MotifLitige;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.PagesHttp;
import com.kartier.support.TransactionsConcurrentes;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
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
 * Parcours des litiges (#9) sur l'application complète : vrais jetons JWT, filtre de sécurité, contrôleurs, use cases,
 * horloge du contexte, adapters JPA, PostgreSQL migré par Flyway (V19), notifications in-app enregistrées en base et
 * Trust Score. Les délais sont franchis en reculant les dates en base, comme le ferait le temps.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LitigesParcoursIT extends AvecPostgresReel {

    private static final String DESCRIPTION = "Le chauffe-eau fuit toujours depuis l'intervention de lundi.";
    private static final String MOTIVATION = "Photos à l'appui : la fuite persiste, intervention partiellement conforme.";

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
    private OuvrirLitigeUseCase ouvrirLitigeUseCase;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Acteur client;
    private Acteur prestataire;
    private Acteur intrus;
    private Acteur admin;
    private Acteur adminDesactive;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT, true);
        prestataire = acteur(UserRole.PRESTATAIRE, true);
        intrus = acteur(UserRole.CLIENT, true);
        admin = acteur(UserRole.ADMIN, true);
        adminDesactive = acteur(UserRole.ADMIN, false);
    }

    @Test
    @DisplayName("signalement → médiation → arbitrage → décision : chacun à son tour, dans les délais, notifié")
    void parcoursComplet() throws Exception {
        UUID demande = demande("EN_COURS", LocalDateTime.now().minusDays(1));

        ouvrir(intrus, demande, "AUTRE").andExpect(status().isForbidden());
        ouvrir(client, demande, "NON_PAIEMENT").andExpect(status().isBadRequest());
        String litige = idDe(ouvrir(client, demande, "PRESTATION_NON_CONFORME")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.statut").value("OPEN"))
            .andExpect(jsonPath("$.auteurId").value(client.id().toString()))
            .andExpect(jsonPath("$.fondsBloques").value(true)));
        ouvrir(prestataire, demande, "NON_PAIEMENT").andExpect(status().isConflict());
        situation(admin, demande).andExpect(jsonPath("$.etat").value("BLOQUE"));

        action(client, litige, "escalate").andExpect(status().isConflict());
        action(intrus, litige, "escalate").andExpect(status().isForbidden());
        lire(intrus, litige).andExpect(status().isForbidden());
        lire(prestataire, litige).andExpect(status().isOk());
        action(prestataire, litige, "escalate").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("MEDIATION"))
            .andExpect(jsonPath("$.mediationDemandeePar").value("DEFENDEUR"));
        action(client, litige, "withdraw").andExpect(status().isConflict());
        // La file est partagée avec les autres tests et paginée (#32) : lue en entier, page après page.
        assertThat(PagesHttp.toutes(mvc, json, "/api/v1/admin/disputes", admin.jeton()))
            .extracting(element -> element.get("id").asText()).contains(litige);
        resoudre(admin, litige, "{\"enFaveurDe\": \"PARTAGE\", \"motivation\": \"" + MOTIVATION + "\"}")
            .andExpect(status().isBadRequest());

        action(client, litige, "escalate").andExpect(status().isConflict());
        reculer("mediation_le", litige, 73);
        action(client, litige, "escalate").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("ARBITRATION"))
            .andExpect(jsonPath("$.arbitrageDemandePar").value("AUTEUR"));
        action(prestataire, litige, "escalate").andExpect(status().isConflict());

        String decision = "{\"enFaveurDe\": \"PARTAGE\", \"partPrestatairePourcent\": 40, \"motivation\": \"" + MOTIVATION + "\"}";
        resoudre(prestataire, litige, decision).andExpect(status().isForbidden());
        resoudre(adminDesactive, litige, decision).andExpect(status().isForbidden());
        resoudre(admin, litige, decision).andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("RESOLVED"))
            .andExpect(jsonPath("$.fondsBloques").value(false))
            .andExpect(jsonPath("$.decision.partPrestatairePourcent").value(40))
            .andExpect(jsonPath("$.decision.decideePar").value(admin.id().toString()))
            .andExpect(jsonPath("$.decision.etape").value("ARBITRATION"));
        resoudre(admin, litige, decision).andExpect(status().isConflict());
        situation(admin, demande).andExpect(status().isOk())
            .andExpect(jsonPath("$.etat").value("DECISION_A_APPLIQUER"))
            .andExpect(jsonPath("$.decision.enFaveurDe").value("PARTAGE"));
        situation(client, demande).andExpect(status().isForbidden());
        ouvrir(prestataire, demande, "NON_PAIEMENT").andExpect(status().isConflict());

        assertThat(notificationsDe(prestataire)).containsExactly("Litige ouvert", "Arbitrage demandé", "Litige tranché");
        assertThat(notificationsDe(client)).containsExactly("Médiation demandée", "Litige tranché");
        assertThat(notificationsDe(admin)).containsExactly("Litige à concilier", "Litige à trancher");
        assertThat(notificationsDe(adminDesactive)).isEmpty();
        assertThat(notificationsDe(intrus)).isEmpty();
    }

    @Test
    @DisplayName("retrait : fonds débloqués, définitif pour l'auteur ; l'autre partie peut encore ouvrir le sien")
    void retrait() throws Exception {
        UUID demande = demande("TERMINEE", LocalDateTime.now().minusDays(2));
        String litige = idDe(ouvrir(client, demande, "RETARD_OU_ABSENCE").andExpect(status().isCreated()));

        action(prestataire, litige, "withdraw").andExpect(status().isForbidden());
        action(client, litige, "withdraw").andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("CLOSED"));
        situation(admin, demande).andExpect(jsonPath("$.etat").value("LIBRE"))
            .andExpect(jsonPath("$.fondsBloques").value(false));
        ouvrir(client, demande, "AUTRE").andExpect(status().isConflict());
        ouvrir(prestataire, demande, "NON_PAIEMENT").andExpect(status().isCreated());

        mvc.perform(get("/api/v1/demandes/{id}/disputes", demande).header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].roleAuteur").value("PRESTATAIRE"))
            .andExpect(jsonPath("$[1].statut").value("CLOSED"));
        mvc.perform(get("/api/v1/demandes/{id}/disputes", demande).header(HttpHeaders.AUTHORIZATION, "Bearer " + intrus.jeton()))
            .andExpect(status().isForbidden());
        assertThat(notificationsDe(prestataire)).containsExactly("Litige ouvert", "Litige retiré");
    }

    @Test
    @DisplayName("délai de signalement : 7 jours après la clôture de la demande ; une demande non acceptée n'est pas contestable")
    void delaiDeSignalement() throws Exception {
        ouvrir(client, demande("TERMINEE", LocalDateTime.now().minusDays(8)), "AUTRE").andExpect(status().isConflict());
        ouvrir(client, demande("TERMINEE", LocalDateTime.now().minusDays(6)), "AUTRE").andExpect(status().isCreated());
        ouvrir(client, demande("OUVERTE", LocalDateTime.now()), "AUTRE").andExpect(status().isConflict());
        ouvrir(client, UUID.randomUUID(), "AUTRE").andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/disputes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"demandeId\": \"" + UUID.randomUUID() + "\", \"motif\": \"AUTRE\", \"description\": \"" + DESCRIPTION + "\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Trust Score : un litige perdu en partie pèse sur la métrique LITIGES du prestataire")
    void trustScore() throws Exception {
        for (int i = 0; i < 3; i++) {
            demande("TERMINEE", LocalDateTime.now().minusDays(10));
        }
        UUID demande = demande("EN_COURS", LocalDateTime.now().minusDays(1));
        String litige = idDe(ouvrir(client, demande, "PRESTATION_NON_CONFORME").andExpect(status().isCreated()));
        action(prestataire, litige, "escalate").andExpect(status().isOk());
        resoudre(admin, litige, "{\"enFaveurDe\": \"PARTAGE\", \"partPrestatairePourcent\": 40, \"motivation\": \""
            + MOTIVATION + "\"}").andExpect(status().isOk());

        // 4 prestations dont l'issue est connue, 0,6 litige perdu : (400 − 60) / 400 = 85 %
        mvc.perform(get("/api/v1/prestataires/{id}/trust-score", prestataire.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.metriques[4].code").value("LITIGES"))
            .andExpect(jsonPath("$.metriques[4].statut").value("DISPONIBLE"))
            .andExpect(jsonPath("$.metriques[4].valeur").value(85.0))
            .andExpect(jsonPath("$.metriques[4].observations").value(4));
    }

    @Test
    @DisplayName("concurrence réelle : deux ouvertures simultanées sur la même demande, la seconde attend le verrou et reçoit 409")
    void ouverturesConcurrentes() throws Exception {
        UUID demande = demande("EN_COURS", LocalDateTime.now().minusDays(1));
        TransactionsConcurrentes concurrentes = new TransactionsConcurrentes(new TransactionTemplate(transactionManager), jdbc);

        Throwable echecDeLaSeconde = concurrentes.jouer(
            () -> ouvrirLitigeUseCase.execute(new OuvrirLitigeUseCase.Command(demande, client.id(),
                MotifLitige.PRESTATION_NON_CONFORME, DESCRIPTION)),
            () -> ouvrirLitigeUseCase.execute(new OuvrirLitigeUseCase.Command(demande, prestataire.id(),
                MotifLitige.NON_PAIEMENT, DESCRIPTION)));

        assertThat(echecDeLaSeconde).isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.LITIGE_EN_COURS);
        assertThat(jdbc.queryForList("SELECT auteur_id FROM disputes WHERE demande_id = ?", UUID.class, demande))
            .containsExactly(client.id());
        assertThat(notificationsDe(client)).isEmpty();
        assertThat(notificationsDe(prestataire)).containsExactly("Litige ouvert");
    }

    private ResultActions ouvrir(Acteur acteur, UUID demandeId, String motif) throws Exception {
        return mvc.perform(post("/api/v1/disputes")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"demandeId\": \"" + demandeId + "\", \"motif\": \"" + motif + "\", \"description\": \"" + DESCRIPTION + "\"}"));
    }

    private ResultActions action(Acteur acteur, String litige, String action) throws Exception {
        return mvc.perform(put("/api/v1/disputes/{id}/" + action, litige)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions lire(Acteur acteur, String litige) throws Exception {
        return mvc.perform(get("/api/v1/disputes/{id}", litige).header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions resoudre(Acteur acteur, String litige, String corps) throws Exception {
        return mvc.perform(put("/api/v1/admin/disputes/{id}/resolve", litige)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON)
            .content(corps));
    }

    private ResultActions situation(Acteur acteur, UUID demandeId) throws Exception {
        return mvc.perform(get("/api/v1/admin/demandes/{id}/dispute-status", demandeId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    /** Recule une date d'étape du litige, comme si le temps avait passé. */
    private void reculer(String colonne, String litige, int heures) {
        jdbc.update("UPDATE disputes SET ouvert_le = ouvert_le - make_interval(hours => ?), "
            + colonne + " = " + colonne + " - make_interval(hours => ?) WHERE id = ?", heures, heures, UUID.fromString(litige));
    }

    private String idDe(ResultActions resultat) throws Exception {
        JsonNode corps = json.readTree(resultat.andReturn().getResponse().getContentAsString());
        return corps.get("id").asText();
    }

    private List<String> notificationsDe(Acteur acteur) {
        return jdbc.queryForList("SELECT titre FROM notifications WHERE user_id = ? ORDER BY created_at, titre",
            String.class, acteur.id());
    }

    private Acteur acteur(UserRole role, boolean actif) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif) VALUES (?, ?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name(), actif);
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private UUID demande(String statut, LocalDateTime majLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at)
            VALUES (?, ?, ?, 'PLOMBERIE', 'Chauffe-eau qui fuit', ?, ?, ?)
            """, id, client.id(), prestataire.id(), statut, Timestamp.valueOf(majLe.minusDays(1)), Timestamp.valueOf(majLe));
        return id;
    }

    private record Acteur(UUID id, String jeton) {
    }
}
