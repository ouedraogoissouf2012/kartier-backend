package com.kartier.integration;

import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.video.SignalVideo;
import com.kartier.support.AvecPostgresReel;
import com.kartier.web.websocket.DestinationVideo;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours de la consultation vidéo (#40) sur l'application complète : vrais jetons JWT, filtre et règles de sécurité,
 * contrôleurs, use cases, PostgreSQL migré par Flyway (V30).
 *
 * <p>Les trois critères de l'issue y sont vérifiés tels qu'un client les reçoit :
 * <ol>
 *   <li>le choix technique est visible dans le contrat : la réponse porte la destination STOMP de la session, et les
 *       signaux montent par l'API ;</li>
 *   <li>seuls le client et le prestataire de la demande ouvrent, rejoignent et échangent des signaux ;</li>
 *   <li>le journal des sessions est lisible par les deux, avec issue et durée, et sans aucun contenu de signal.</li>
 * </ol>
 *
 * <p>Ce que ni un test de contrôleur ni un test d'adapter ne voit : qu'un tiers authentifié est arrêté sur chacune des
 * cinq routes, que la destination annoncée est bien celle que la liste blanche STOMP reconnaît, et qu'une consultation
 * terminée laisse la demande libre pour la suivante.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ConsultationVideoParcoursIT extends AvecPostgresReel {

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

    private Acteur client;
    private Acteur prestataire;
    private Acteur tiers;
    private UUID demande;

    @BeforeEach
    void acteurs() {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        tiers = acteur(UserRole.CLIENT);
        demande = demande("EN_COURS");
    }

    @Test
    @DisplayName("critères 1 et 3 : le parcours complet, de la proposition au journal")
    void parcoursComplet() throws Exception {
        UUID session = UUID.fromString(ouvrir(client).andExpect(status().isCreated())
            .andExpect(jsonPath("$.statut").value("PROPOSEE"))
            .andExpect(jsonPath("$.initiateurId").value(client.id().toString()))
            .andExpect(jsonPath("$.destinataireId").value(prestataire.id().toString()))
            .andExpect(jsonPath("$.dureeSecondes").doesNotExist())
            .andReturn().getResponse().getContentAsString()
            .replaceAll(".*\"id\":\"([^\"]+)\".*", "$1"));

        // Critère 1 : la destination annoncée par l'API est exactement celle que la liste blanche STOMP reconnaît.
        journal(client).andExpect(jsonPath("$[0].destination").value(DestinationVideo.de(session)));
        assertThat(DestinationVideo.sessionEcoutee(DestinationVideo.de(session))).contains(session);

        // L'offre circule dès la proposition : l'appelant négocie avant que l'autre ait décroché.
        signal(client, session, "OFFRE", "v=0\\r\\no=- 42 2 IN IP4 127.0.0.1\\r\\n")
            .andExpect(status().isAccepted());

        repondre(prestataire, session, "REJOINDRE").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("EN_COURS"));
        signal(prestataire, session, "REPONSE", "v=0\\r\\n").andExpect(status().isAccepted());
        signal(client, session, "CANDIDAT", "candidate:1 1 UDP 2130706431 192.0.2.1 54321 typ host")
            .andExpect(status().isAccepted());

        terminer(prestataire, session).andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("TERMINEE"))
            .andExpect(jsonPath("$.dureeSecondes").isNumber());

        // Critère 3 : le journal, lisible par les deux, avec l'issue et la durée — et aucun signal.
        for (Acteur participant : new Acteur[] {client, prestataire}) {
            String corps = journal(participant).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].statut").value("TERMINEE"))
                .andExpect(jsonPath("$[0].dureeSecondes").isNumber())
                .andReturn().getResponse().getContentAsString();
            assertThat(corps).as("le journal ne porte aucun contenu de signal")
                .doesNotContain("v=0").doesNotContain("candidate:").doesNotContain("192.0.2.1");
        }
    }

    @Test
    @DisplayName("critère 2 : un tiers authentifié est refusé sur les cinq routes, sans rien apprendre")
    void tiersRefuseSurToutesLesRoutes() throws Exception {
        UUID session = ouvrirEtRecupererId(client);

        ouvrir(tiers).andExpect(status().isForbidden());
        journal(tiers).andExpect(status().isForbidden());
        repondre(tiers, session, "REJOINDRE").andExpect(status().isForbidden());
        terminer(tiers, session).andExpect(status().isForbidden());
        signal(tiers, session, "OFFRE", "v=0").andExpect(status().isForbidden());

        // Rien n'a bougé : la session est toujours proposée, et le journal n'a qu'une ligne.
        journal(client).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].statut").value("PROPOSEE"));
    }

    @Test
    @DisplayName("critère 2 : l'initiateur ne répond pas à sa propre proposition")
    void initiateurNeRepondPas() throws Exception {
        UUID session = ouvrirEtRecupererId(client);

        repondre(client, session, "REJOINDRE").andExpect(status().isForbidden());
        repondre(client, session, "DECLINER").andExpect(status().isForbidden());
        // Il peut en revanche la retirer : c'est sa proposition.
        terminer(client, session).andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("TERMINEE"));
    }

    @Test
    @DisplayName("une seule consultation à la fois ; une fois close, la demande est de nouveau libre")
    void uneSeuleALaFois() throws Exception {
        UUID premiere = ouvrirEtRecupererId(client);

        ouvrir(prestataire).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SESSION_VIDEO_DEJA_OUVERTE"));

        repondre(prestataire, premiere, "DECLINER").andExpect(status().isOk());
        ouvrir(prestataire).andExpect(status().isCreated());
        journal(client).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @DisplayName("une demande terminée n'ouvre plus de consultation, et son journal reste lisible")
    void demandeClose() throws Exception {
        UUID session = ouvrirEtRecupererId(client);
        terminer(client, session).andExpect(status().isOk());
        jdbc.update("UPDATE demandes SET statut = 'TERMINEE' WHERE id = ?", demande);

        ouvrir(client).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DEMANDE_CLOSE_POUR_CONSULTATION"));
        journal(client).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @DisplayName("une session close ne reçoit plus de signal, et ne se termine pas deux fois")
    void sessionClose() throws Exception {
        UUID session = ouvrirEtRecupererId(client);
        terminer(client, session).andExpect(status().isOk());

        signal(client, session, "CANDIDAT", "candidate:1 1 UDP").andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SESSION_VIDEO_CLOSE"));
        terminer(prestataire, session).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("TRANSITION_SESSION_VIDEO_IMPOSSIBLE"));
        repondre(prestataire, session, "REJOINDRE").andExpect(status().isConflict());
    }

    @Test
    @DisplayName("le relais n'est pas un canal de transfert : un contenu hors borne est refusé en 400")
    void contenuHorsBorne() throws Exception {
        UUID session = ouvrirEtRecupererId(client);

        signal(client, session, "CANDIDAT", "v".repeat(SignalVideo.CONTENU_LONGUEUR_MAX + 1))
            .andExpect(status().isBadRequest());
        signal(client, session, "CANDIDAT", "v".repeat(SignalVideo.CONTENU_LONGUEUR_MAX))
            .andExpect(status().isAccepted());
    }

    @Test
    @DisplayName("une demande sans prestataire n'a personne à inviter")
    void demandeSansPrestataireNAPersonneAInviter() throws Exception {
        demande = demandeSansPrestataire();

        ouvrir(client).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("AUCUN_AUTRE_PARTICIPANT_A_CONSULTER"));
    }

    private UUID ouvrirEtRecupererId(Acteur acteur) throws Exception {
        return UUID.fromString(ouvrir(acteur).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString()
            .replaceAll(".*\"id\":\"([^\"]+)\".*", "$1"));
    }

    private ResultActions ouvrir(Acteur acteur) throws Exception {
        return mvc.perform(post("/api/v1/demandes/{id}/consultations-video", demande)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions journal(Acteur acteur) throws Exception {
        return mvc.perform(get("/api/v1/demandes/{id}/consultations-video", demande)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions repondre(Acteur acteur, UUID session, String reponse) throws Exception {
        return mvc.perform(put("/api/v1/consultations-video/{id}", session)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON).content("\"" + reponse + "\""));
    }

    private ResultActions terminer(Acteur acteur, UUID session) throws Exception {
        return mvc.perform(delete("/api/v1/consultations-video/{id}", session)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions signal(Acteur acteur, UUID session, String type, String contenu) throws Exception {
        return mvc.perform(post("/api/v1/consultations-video/{id}/signaux", session)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"type\":\"" + type + "\",\"contenu\":\"" + contenu + "\"}"));
    }

    private UUID demande(String statut) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) "
            + "VALUES (?, ?, ?, ?, ?, ?)", id, client.id(), prestataire.id(), "PLOMBERIE", "Fuite sous l'évier", statut);
        return id;
    }

    private UUID demandeSansPrestataire() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, categorie, titre, statut) VALUES (?, ?, ?, ?, ?)",
            id, client.id(), "PLOMBERIE", "Fuite sous l'évier", "OUVERTE");
        return id;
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
