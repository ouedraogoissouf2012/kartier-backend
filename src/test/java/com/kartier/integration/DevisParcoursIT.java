package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours des devis (#49) sur l'application complète : vrais jetons JWT, filtre de sécurité, contrôleur, use cases,
 * horloge du contexte, adapter JPA, PostgreSQL migré par Flyway et notifications in-app enregistrées en base.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DevisParcoursIT extends AvecPostgresReel {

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
    private Acteur intrus;
    private UUID demande;

    @BeforeEach
    void donnees() {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        intrus = acteur(UserRole.PRESTATAIRE);
        demande = demande("OUVERTE");
    }

    @Test
    @DisplayName("proposition, remplacement, acceptation : seul le bon participant agit, le montant accepté est figé")
    void parcoursNominalEtRefus() throws Exception {
        proposer(intrus, demande, 25_000).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Demande inaccessible"));
        proposer(client, demande, 1).andExpect(status().isForbidden());
        proposer(prestataire, demande, 0).andExpect(status().isBadRequest());
        proposer(prestataire, UUID.randomUUID(), 25_000).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Demande inaccessible"));

        String premier = idDe(proposer(prestataire, demande, 25_000)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.statut").value("PROPOSE"))
            .andExpect(jsonPath("$.prestataireId").value(prestataire.id().toString()))
            .andExpect(jsonPath("$.proposeLe").isNotEmpty()));
        String second = idDe(proposer(prestataire, demande, 30_000).andExpect(status().isCreated()));

        lister(intrus, demande).andExpect(status().isForbidden());
        lister(client, demande).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].id").value(second))
            .andExpect(jsonPath("$[0].statut").value("PROPOSE"))
            .andExpect(jsonPath("$[1].id").value(premier))
            .andExpect(jsonPath("$[1].statut").value("REMPLACE"));

        repondre(prestataire, second, "accepter").andExpect(status().isForbidden());
        repondre(intrus, second, "accepter").andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Devis inaccessible"));
        repondre(client, UUID.randomUUID().toString(), "accepter").andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Devis inaccessible"));
        repondre(client, premier, "accepter").andExpect(status().isConflict());

        repondre(client, second, "accepter").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("ACCEPTE"))
            .andExpect(jsonPath("$.montantXof").value(30_000))
            .andExpect(jsonPath("$.clotureLe").isNotEmpty());

        proposer(prestataire, demande, 40_000).andExpect(status().isConflict());
        repondre(client, second, "refuser").andExpect(status().isConflict());
        repondre(client, second, "accepter").andExpect(status().isConflict());
        lister(prestataire, demande).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].statut").value("ACCEPTE"))
            .andExpect(jsonPath("$[0].montantXof").value(30_000));

        assertThat(notificationsDe(client)).containsExactly("Nouveau devis", "Devis modifié");
        assertThat(notificationsDe(prestataire)).containsExactly("Devis accepté");
        assertThat(notificationsDe(intrus)).isEmpty();
    }

    @Test
    @DisplayName("refus par le client : le prestataire est notifié et peut proposer à nouveau")
    void refusPuisNouvelleProposition() throws Exception {
        String refuse = idDe(proposer(prestataire, demande, 25_000).andExpect(status().isCreated()));

        repondre(prestataire, refuse, "refuser").andExpect(status().isForbidden());
        repondre(client, refuse, "refuser").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("REFUSE"));
        proposer(prestataire, demande, 20_000).andExpect(status().isCreated());

        assertThat(notificationsDe(prestataire)).containsExactly("Devis refusé");
        assertThat(notificationsDe(client)).containsExactly("Nouveau devis", "Nouveau devis");
    }

    @Test
    @DisplayName("demande annulée : aucune proposition ; montant décimal : jamais tronqué ; sans jeton : refusé")
    void refusDEtatEtDeSaisie() throws Exception {
        UUID annulee = demande("ANNULEE");

        proposer(prestataire, annulee, 25_000).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/demandes/{id}/devis", demande)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"montantXof\": 25000.5, \"description\": \"Travaux\"}"))
            .andExpect(status().isBadRequest());
        // Sans contrôle dans le domaine, PostgreSQL refuse l'octet nul et la requête finit en 500.
        mvc.perform(post("/api/v1/demandes/{id}/devis", demande)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"montantXof\": 25000, \"description\": \"Siphon\\u0000joint\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/demandes/{id}/devis", demande)).andExpect(status().isForbidden());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM devis WHERE demande_id IN (?, ?)", Integer.class,
            demande, annulee)).isZero();
    }

    private ResultActions proposer(Acteur acteur, UUID demandeId, long montant) throws Exception {
        return mvc.perform(post("/api/v1/demandes/{id}/devis", demandeId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"montantXof\": " + montant + ", \"description\": \"Remplacement du siphon\"}"));
    }

    private ResultActions lister(Acteur acteur, UUID demandeId) throws Exception {
        return mvc.perform(get("/api/v1/demandes/{id}/devis", demandeId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions repondre(Acteur acteur, String devisId, String reponse) throws Exception {
        return mvc.perform(put("/api/v1/devis/{id}/" + reponse, devisId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private String idDe(ResultActions resultat) throws Exception {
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
