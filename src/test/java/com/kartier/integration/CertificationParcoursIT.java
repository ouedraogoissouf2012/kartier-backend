package com.kartier.integration;

import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.certification.CritereCertification;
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
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours du badge « Artisan Certifié Kartier » (#38) sur l'application complète : vrais jetons JWT, filtre et règles
 * de sécurité, contrôleurs, use cases, PostgreSQL migré par Flyway (V28), notifications in-app.
 *
 * <p>Les quatre critères de l'issue y sont vérifiés tels qu'un client les reçoit, et non pièce par pièce :
 * <ol>
 *   <li>les critères de certification sont publiés, chacun avec son libellé et son état ;</li>
 *   <li>les états s'enchaînent demandé → en revue → certifié, et un refus porte son motif ;</li>
 *   <li>l'historique des décisions est lisible par l'administration ;</li>
 *   <li>le badge apparaît dans le profil public du prestataire.</li>
 * </ol>
 *
 * <p>Ce que ni un test de contrôleur ni un test d'adapter ne voit : qu'un prestataire non éligible est arrêté avant
 * d'atteindre la file, que la notification du refus porte vraiment le motif saisi, et que le profil public — servi par
 * un tout autre contrôleur — montre le badge dès qu'il est attribué.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CertificationParcoursIT extends AvecPostgresReel {

    @DynamicPropertySource
    static void configuration(DynamicPropertyRegistry proprietes) {
        proprietes.add("kartier.jwt.secret", () -> base64Aleatoire(48));
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    private Acteur prestataire;
    private Acteur client;
    private Acteur admin;

    @BeforeEach
    void acteurs() {
        prestataire = acteur(UserRole.PRESTATAIRE);
        client = acteur(UserRole.CLIENT);
        admin = acteur(UserRole.ADMIN);
    }

    @Test
    @DisplayName("critère 1 : les critères sont publiés avec leur libellé, et la demande reste fermée tant qu'il en manque")
    void criteresPublies() throws Exception {
        monBadge().andExpect(status().isOk())
            .andExpect(jsonPath("$.certification.statut").value("NON_DEMANDEE"))
            .andExpect(jsonPath("$.certification.certifie").value(false))
            .andExpect(jsonPath("$.peutDemander").value(false))
            .andExpect(jsonPath("$.criteres.length()").value(CritereCertification.values().length))
            .andExpect(jsonPath("$.criteres[?(@.critere == 'KYC_VALIDE')].rempli").value(false))
            .andExpect(jsonPath("$.criteres[?(@.critere == 'ANCIENNETE')].rempli").value(false));

        // Le dépôt est refusé, et le refus nomme ce qui manque : c'est ce qui rend les critères utilisables.
        demander().andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CRITERES_CERTIFICATION_NON_REMPLIS"))
            .andExpect(jsonPath("$.message").value(
                containsString(CritereCertification.KYC_VALIDE.libelle())));
    }

    @Test
    @DisplayName("critères 2, 3 et 4 : demandé → en revue → certifié, historique lisible, badge au profil public")
    void parcoursJusquAuBadge() throws Exception {
        rendreEligible(prestataire.id());

        monBadge().andExpect(jsonPath("$.peutDemander").value(true));
        demander().andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("DEMANDEE"));

        // Le dossier entre dans la file d'examen de l'administration.
        mvc.perform(get("/api/v1/admin/certifications").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.jeton()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.prestataireId == '" + prestataire.id() + "')].statut").value("DEMANDEE"));

        decider("{\"statut\": \"EN_REVUE\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("EN_REVUE"))
            .andExpect(jsonPath("$.priseEnRevuePar").value(admin.id().toString()));

        decider("{\"statut\": \"CERTIFIEE\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("CERTIFIEE"))
            .andExpect(jsonPath("$.certifie").value(true));

        // Critère 3 : l'historique des décisions, de la plus ancienne à la plus récente, avec leurs auteurs.
        mvc.perform(get("/api/v1/admin/users/{id}/certification", prestataire.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.jeton()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.historique.length()").value(3))
            .andExpect(jsonPath("$.historique[0].statut").value("DEMANDEE"))
            .andExpect(jsonPath("$.historique[0].auteurId").value(prestataire.id().toString()))
            .andExpect(jsonPath("$.historique[1].statut").value("EN_REVUE"))
            .andExpect(jsonPath("$.historique[1].auteurId").value(admin.id().toString()))
            .andExpect(jsonPath("$.historique[2].statut").value("CERTIFIEE"));

        // Critère 4 : le badge au profil public, servi par un tout autre contrôleur, et lu ici par un client.
        mvc.perform(get("/api/v1/users/{id}/profile", prestataire.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.certifie").value(true));

        // Le compte est marqué vérifié : c'est la source de la métrique VERIFICATION du Trust Score (#6).
        assertThat(
                jdbc.queryForObject("SELECT verifie FROM users WHERE id = ?", Boolean.class, prestataire.id()))
            .as("l'attribution du badge marque le compte vérifié")
            .isTrue();

        // Le badge est acquis : plus aucune demande n'est recevable.
        demander().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DEJA_CERTIFIE"));
    }

    @Test
    @DisplayName("refus motivé : le motif revient au prestataire, dans sa réponse comme dans sa notification")
    void refusMotive() throws Exception {
        rendreEligible(prestataire.id());
        demander().andExpect(status().isOk());

        decider("{\"statut\": \"REFUSEE\", \"motif\": \"Justificatifs incomplets\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("REFUSEE"))
            .andExpect(jsonPath("$.motifRefus").value("Justificatifs incomplets"));

        monBadge().andExpect(jsonPath("$.certification.motifRefus").value("Justificatifs incomplets"))
            .andExpect(jsonPath("$.peutDemander").value(false))
            .andExpect(jsonPath("$.prochaineDemandePossibleLe").isNotEmpty());

        mvc.perform(get("/api/v1/notifications").header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].message").value(
                containsString("Justificatifs incomplets")));

        // Le profil public ne porte pas le badge, et le compte n'est pas marqué vérifié.
        mvc.perform(get("/api/v1/users/{id}/profile", prestataire.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(jsonPath("$.certifie").value(false));
        assertThat(
                jdbc.queryForObject("SELECT verifie FROM users WHERE id = ?", Boolean.class, prestataire.id()))
            .isFalse();

        // Une nouvelle demande avant la fin du délai est refusée, avec sa propre raison.
        demander().andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("NOUVELLE_DEMANDE_TROP_TOT"));
    }

    @Test
    @DisplayName("cloisonnement : un client n'a pas de badge, et le prestataire n'atteint pas l'administration")
    void cloisonnement() throws Exception {
        mvc.perform(get("/api/v1/prestataires/certification").header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/certifications")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton()))
            .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/admin/users/{id}/certification", prestataire.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton())
                .contentType(MediaType.APPLICATION_JSON).content("{\"statut\": \"CERTIFIEE\"}"))
            .andExpect(status().isForbidden());
    }

    private ResultActions monBadge() throws Exception {
        return mvc.perform(get("/api/v1/prestataires/certification")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton()));
    }

    private ResultActions demander() throws Exception {
        return mvc.perform(post("/api/v1/prestataires/certification")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton()));
    }

    private ResultActions decider(String corps) throws Exception {
        return mvc.perform(put("/api/v1/admin/users/{id}/certification", prestataire.id())
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.jeton())
            .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    /**
     * Rend le prestataire éligible : compte assez ancien, pièce d'identité validée, et assez d'évaluations révélées
     * d'une note suffisante. Les évaluations sont posées en base plutôt que jouées par l'API : ce parcours porte sur
     * le badge, et le double aveugle des évaluations (#7) a le sien.
     */
    private void rendreEligible(UUID prestataireId) {
        LocalDateTime inscription = LocalDateTime.now()
            .minus(CritereCertification.ANCIENNETE_MINIMALE).minusDays(1);
        jdbc.update("UPDATE users SET created_at = ? WHERE id = ?", Timestamp.valueOf(inscription), prestataireId);
        jdbc.update("INSERT INTO kyc_dossiers (prestataire_id, statut, cle_document, type_document, soumis_le, "
                + "decide_le, decide_par) VALUES (?, 'APPROVED', ?, 'PNG', ?, ?, ?)",
            prestataireId, UUID.randomUUID().toString(), Timestamp.valueOf(inscription.plusDays(1)),
            Timestamp.valueOf(inscription.plusDays(2)), admin.id());
        for (long i = 0; i < CritereCertification.EVALUATIONS_MINIMALES; i++) {
            UUID demande = UUID.randomUUID();
            jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) "
                + "VALUES (?, ?, ?, 'PLOMBERIE', 'Intervention', 'TERMINEE')", demande, client.id(), prestataireId);
            jdbc.update("INSERT INTO evaluations (id, demande_id, evaluateur_id, evalue_id, note, commentaire, "
                    + "created_at, revealed_at) VALUES (?, ?, ?, ?, ?, 'Travail soigne', ?, ?)",
                UUID.randomUUID(), demande, client.id(), prestataireId,
                CritereCertification.NOTE_MOYENNE_MINIMALE + 1,
                Timestamp.valueOf(inscription.plusDays(10 + i)), Timestamp.valueOf(inscription.plusDays(11 + i)));
        }
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        return new Acteur(id, jetons.generateToken(User.builder().id(id).email(email).role(role).build()));
    }

    private static String base64Aleatoire(int octets) {
        byte[] valeur = new byte[octets];
        new SecureRandom().nextBytes(valeur);
        return Base64.getEncoder().encodeToString(valeur);
    }

    private record Acteur(UUID id, String jeton) {
    }
}
