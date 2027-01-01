package com.kartier.integration;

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

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrôle d'accès par rôle sur les services et les demandes (#24), sur l'application complète : vrais jetons JWT, filtre
 * de sécurité, {@code @PreAuthorize}, use cases, adapters JPA et PostgreSQL migré par Flyway. Chaque refus est vérifié
 * en base : rien n'est écrit, personne n'est notifié.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccesParRoleParcoursIT extends AvecPostgresReel {

    private static final String SERVICE = "{\"categorie\": \"PLOMBERIE\", \"titre\": \"Réparation de fuite\", \"tarif\": 15000}";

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

    private Acteur client;
    private Acteur prestataire;
    private Acteur admin;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT, true);
        prestataire = acteur(UserRole.PRESTATAIRE, true);
        admin = acteur(UserRole.ADMIN, true);
    }

    @Test
    @DisplayName("publier un service : prestataire 201 ; client, administrateur, sans jeton 403 ; aucun service pour les refusés")
    void publierUnService() throws Exception {
        publier(prestataire).andExpect(status().isCreated())
            .andExpect(jsonPath("$.prestataireId").value(prestataire.id().toString()))
            .andExpect(jsonPath("$.disponible").value(true));

        publier(client).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Accès refusé"));
        publier(admin).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Accès refusé"));
        mvc.perform(post("/api/v1/services").contentType(MediaType.APPLICATION_JSON).content(SERVICE))
            .andExpect(status().isForbidden());

        assertThat(servicesDe(prestataire)).isEqualTo(1);
        assertThat(servicesDe(client)).isZero();
        assertThat(servicesDe(admin)).isZero();
    }

    @Test
    @DisplayName("créer une demande : client 201, avec ou sans prestataire ; prestataire (même pour lui-même), administrateur 403")
    void creerUneDemande() throws Exception {
        creer(client, prestataire.id()).andExpect(status().isCreated())
            .andExpect(jsonPath("$.clientId").value(client.id().toString()))
            .andExpect(jsonPath("$.prestataireId").value(prestataire.id().toString()))
            .andExpect(jsonPath("$.statut").value("OUVERTE"));
        creer(client, null).andExpect(status().isCreated())
            .andExpect(jsonPath("$.prestataireId").doesNotExist());

        Acteur autrePrestataire = acteur(UserRole.PRESTATAIRE, true);
        creer(prestataire, autrePrestataire.id()).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Accès refusé"));
        creer(prestataire, prestataire.id()).andExpect(status().isForbidden());
        creer(admin, prestataire.id()).andExpect(status().isForbidden());

        assertThat(demandesDe(client)).isEqualTo(2);
        assertThat(demandesDe(prestataire)).isZero();
        assertThat(demandesDe(admin)).isZero();
        assertThat(demandesAdresseesA(autrePrestataire)).isZero();
        assertThat(notificationsDe(prestataire)).containsExactly("Nouvelle demande");
        assertThat(notificationsDe(autrePrestataire)).isEmpty();
    }

    @Test
    @DisplayName("prestataire visé inexistant, client, administrateur ou désactivé : 403, même message ; ni demande ni notification")
    void prestataireViseInvalide() throws Exception {
        Acteur autreClient = acteur(UserRole.CLIENT, true);
        Acteur prestataireDesactive = acteur(UserRole.PRESTATAIRE, false);

        for (UUID vise : List.of(UUID.randomUUID(), autreClient.id(), client.id(), admin.id(), prestataireDesactive.id())) {
            creer(client, vise).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Prestataire inaccessible"));
        }

        assertThat(demandesDe(client)).isZero();
        assertThat(notificationsDe(autreClient)).isEmpty();
        assertThat(notificationsDe(admin)).isEmpty();
        assertThat(notificationsDe(prestataireDesactive)).isEmpty();
    }

    @Test
    @DisplayName("le rôle et l'état font foi en base, pas dans le jeton : compte désactivé en base 403, rôle différent 401 (#29)")
    void laBaseFaitFoi() throws Exception {
        jdbc.update("UPDATE users SET actif = FALSE WHERE id IN (?, ?)", client.id(), prestataire.id());
        creer(client, null).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMPTE_DESACTIVE"))
            .andExpect(jsonPath("$.message").value("Compte désactivé"));
        publier(prestataire).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMPTE_DESACTIVE"))
            .andExpect(jsonPath("$.message").value("Compte désactivé"));

        // Aucun endpoint ne change un rôle : la base est modifiée directement pour simuler un jeton émis avant le changement.
        // Depuis #29, le jeton qui ne décrit plus le compte est révoqué dès le filtre ; le contrôle du rôle par le use case
        // (ADR 0007) reste en défense en profondeur, prouvé par ses tests unitaires.
        Acteur devenuPrestataire = acteur(UserRole.CLIENT, true);
        Acteur devenuClient = acteur(UserRole.PRESTATAIRE, true);
        jdbc.update("UPDATE users SET role = 'PRESTATAIRE' WHERE id = ?", devenuPrestataire.id());
        jdbc.update("UPDATE users SET role = 'CLIENT' WHERE id = ?", devenuClient.id());
        creer(devenuPrestataire, null).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("SESSION_REVOQUEE"));
        publier(devenuClient).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("SESSION_REVOQUEE"));

        assertThat(demandesDe(client)).isZero();
        assertThat(demandesDe(devenuPrestataire)).isZero();
        assertThat(servicesDe(prestataire)).isZero();
        assertThat(servicesDe(devenuClient)).isZero();
    }

    @Test
    @DisplayName("mes demandes au client, demandes reçues au prestataire : 200 pour le bon rôle, 403 pour les autres")
    void listesParRole() throws Exception {
        String demande = json.readTree(creer(client, prestataire.id()).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString()).get("id").asText();

        lister("mes-demandes", client).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(demande));
        lister("recues", prestataire).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(demande));

        lister("mes-demandes", prestataire).andExpect(status().isForbidden());
        lister("mes-demandes", admin).andExpect(status().isForbidden());
        lister("recues", client).andExpect(status().isForbidden());
        lister("recues", admin).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/demandes/mes-demandes")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/demandes/recues")).andExpect(status().isForbidden());
    }

    private ResultActions publier(Acteur acteur) throws Exception {
        return mvc.perform(post("/api/v1/services")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON)
            .content(SERVICE));
    }

    private ResultActions creer(Acteur acteur, UUID prestataireId) throws Exception {
        String corps = """
            {"prestataireId": %s, "categorie": "PLOMBERIE", "titre": "Fuite sous l'évier"}
            """.formatted(prestataireId == null ? "null" : "\"" + prestataireId + "\"");
        return mvc.perform(post("/api/v1/demandes")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON)
            .content(corps));
    }

    private ResultActions lister(String liste, Acteur acteur) throws Exception {
        return mvc.perform(get("/api/v1/demandes/" + liste).header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private int servicesDe(Acteur acteur) {
        return jdbc.queryForObject("SELECT count(*) FROM services_offerts WHERE prestataire_id = ?", Integer.class, acteur.id());
    }

    private int demandesDe(Acteur acteur) {
        return jdbc.queryForObject("SELECT count(*) FROM demandes WHERE client_id = ?", Integer.class, acteur.id());
    }

    private int demandesAdresseesA(Acteur acteur) {
        return jdbc.queryForObject("SELECT count(*) FROM demandes WHERE prestataire_id = ?", Integer.class, acteur.id());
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

    private record Acteur(UUID id, String jeton) {
    }
}
