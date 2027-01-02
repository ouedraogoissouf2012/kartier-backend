package com.kartier.integration;

import com.kartier.application.port.in.EscaladerNotificationUseCase;
import com.kartier.application.port.in.ListerNotificationsAEscaladerUseCase;
import com.kartier.application.port.out.CanalNotificationPort;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.HorlogeDecalable;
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

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours de la cascade des notifications (#39) sur l'application complète : vrais jetons JWT, filtre et règles de
 * sécurité, contrôleurs, use cases, PostgreSQL migré par Flyway (V29), et les adapters de canaux réellement déclarés.
 *
 * <p>Les quatre critères de l'issue y sont vérifiés tels qu'un client les reçoit, et non pièce par pièce :
 * <ol>
 *   <li>une abstraction par canal : les adapters déclarés couvrent exactement la cascade, un par canal ;</li>
 *   <li>le suivi d'ouverture : lire sa boîte arrête la cascade ;</li>
 *   <li>l'escalade planifiée et idempotente : un barreau par passage, rejouée sans effet ;</li>
 *   <li>les préférences respectées : un canal refusé par l'API n'est jamais tenté.</li>
 * </ol>
 *
 * <p>L'horloge est décalable : le test fait passer les délais au lieu de les attendre. La planification elle-même
 * n'est pas déclenchée — ce sont ses deux use cases qui sont joués, dans le même ordre.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CascadeNotificationsParcoursIT extends AvecPostgresReel {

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
    private HorlogeDecalable horloge;

    @Autowired
    private NotificationPort notificationPort;

    @Autowired
    private ListerNotificationsAEscaladerUseCase listerAEscalader;

    @Autowired
    private EscaladerNotificationUseCase escalader;

    @Autowired
    private List<CanalNotificationPort> adaptersDeCanaux;

    private UUID utilisateur;
    private String jeton;

    @BeforeEach
    void acteur() {
        // L'horloge est un bean, donc partagée par les méthodes de cette classe : sans remise à zéro, le décalage de
        // l'une ferait paraître les notifications de la suivante vieilles de plusieurs heures.
        horloge.reinitialiser();
        utilisateur = UUID.randomUUID();
        String email = utilisateur + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, 'CLIENT')",
            utilisateur, "Destinataire", email, "!aucune-connexion");
        jeton = jetons.generateToken(User.builder().id(utilisateur).email(email).role(UserRole.CLIENT).build());
    }

    /** Crée une notification par le port que tous les use cases métier utilisent, et rend son identifiant. */
    private UUID notifier(String titre) {
        notificationPort.send(new Notification(utilisateur, titre, "Corps de la notification"));
        return jdbc.queryForObject("SELECT id FROM notifications WHERE user_id = ? AND titre = ?", UUID.class,
            utilisateur, titre);
    }

    /**
     * Un passage de la planification, sur <b>cette</b> notification : ce que la planification fait de chacune de
     * celles que la file lui rend.
     *
     * <p>La file elle-même n'est pas parcourue ici. La base est partagée par toutes les classes d'IT et contient des
     * centaines de notifications non lues d'autres tests, toutes dans la fenêtre d'escalade : la plus récente — celle
     * de ce test — sort du lot borné que la file rend, et parcourir ce lot escaladerait les notifications d'autrui.
     * Que la file contienne bien les non lues de la fenêtre, dans l'ordre et bornées, est établi par
     * {@code EscaladeNotificationPersistenceAdapterIT} sur un jeu de données maîtrisé.
     */
    private Optional<CanalNotification> unPassage(UUID notification) {
        return escalader.execute(notification).canal();
    }

    /** La file rend bien quelque chose à escalader : le mécanisme est branché de bout en bout. */
    private boolean fileNonVide() {
        return !listerAEscalader.execute().isEmpty();
    }

    private List<Map<String, Object>> envois(UUID notification) {
        return jdbc.queryForList("SELECT canal, issue FROM notification_envois WHERE notification_id = ? "
            + "ORDER BY tente_le, canal", notification);
    }

    @Test
    @DisplayName("critère 1 : un adapter par canal de la cascade, ni deux ni aucun")
    void unAdapterParCanal() {
        assertThat(adaptersDeCanaux).extracting(CanalNotificationPort::canal)
            .containsExactlyInAnyOrderElementsOf(CanalNotification.escalades());
    }

    @Test
    @DisplayName("critère 3 : la cascade monte d'un barreau par passage, et s'arrête une fois épuisée")
    void cascadeBarreauParBarreau() {
        UUID notification = notifier("Cascade complete");

        assertThat(fileNonVide()).as("la file rend des notifications à escalader").isTrue();
        assertThat(unPassage(notification)).contains(CanalNotification.PUSH);
        assertThat(unPassage(notification)).as("le SMS n'est pas encore dû").isEmpty();

        horloge.avancer(CanalNotification.PAS_D_ESCALADE);
        assertThat(unPassage(notification)).contains(CanalNotification.SMS);

        horloge.avancer(CanalNotification.PAS_D_ESCALADE);
        assertThat(unPassage(notification)).contains(CanalNotification.WHATSAPP);

        horloge.avancer(CanalNotification.PAS_D_ESCALADE);
        assertThat(unPassage(notification)).as("cascade épuisée").isEmpty();

        // Aucun fournisseur n'est configuré : les trois tentatives sont tracées indisponibles, et c'est ce qui permet
        // à la cascade de monter au lieu de retenter le push indéfiniment.
        assertThat(envois(notification)).hasSize(3)
            .allSatisfy(envoi -> assertThat(envoi).containsEntry("issue", "INDISPONIBLE"));
        assertThat(envois(notification)).extracting(envoi -> envoi.get("canal"))
            .containsExactly("PUSH", "SMS", "WHATSAPP");
    }

    @Test
    @DisplayName("critère 2 : lire sa boîte arrête la cascade, et aucune relance ne suit")
    void ouvrirArreteLaCascade() {
        UUID notification = notifier("Lue avant le SMS");
        unPassage(notification);

        mvc_lireToutes();

        horloge.avancer(CanalNotification.PAS_D_ESCALADE.multipliedBy(2));
        unPassage(notification);

        assertThat(envois(notification)).as("seul le push, tenté avant l'ouverture").hasSize(1);
        assertThat(jdbc.queryForObject("SELECT lue_le IS NOT NULL FROM notifications WHERE id = ?", Boolean.class,
            notification)).as("l'ouverture est datée").isTrue();
    }

    @Test
    @DisplayName("critère 4 : un canal refusé par l'API n'est jamais tenté")
    void canalRefuseJamaisTente() throws Exception {
        mvc.perform(put("/api/v1/notifications/preferences")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton)
                .contentType(MediaType.APPLICATION_JSON).content("{\"push\": false, \"sms\": false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.canaux[?(@.canal == 'PUSH')].accepte").value(false))
            .andExpect(jsonPath("$.canaux[?(@.canal == 'SMS')].accepte").value(false));

        UUID notification = notifier("Push et SMS refuses");
        unPassage(notification);
        horloge.avancer(CanalNotification.PAS_D_ESCALADE);
        unPassage(notification);
        horloge.avancer(CanalNotification.PAS_D_ESCALADE);
        unPassage(notification);

        assertThat(envois(notification)).extracting(envoi -> envoi.get("canal"))
            .as("seul WhatsApp reste accepté")
            .containsExactly("WHATSAPP");
    }

    /**
     * Rejouer une escalade ne renvoie rien : la réservation est déjà posée. C'est ce qui rend la planification sûre à
     * plusieurs instances, et un passage répété sans effet.
     */
    @Test
    @DisplayName("critère 3 : rejouer un passage n'envoie rien de plus")
    void passageRejoueSansEffet() {
        UUID notification = notifier("Passage rejoue");

        unPassage(notification);
        unPassage(notification);
        unPassage(notification);

        assertThat(envois(notification)).hasSize(1);
    }

    @Test
    @DisplayName("les préférences se relisent après modification, et la boîte de réception n'y est pas refusable")
    void preferencesRelues() throws Exception {
        mvc.perform(put("/api/v1/notifications/preferences")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton)
                .contentType(MediaType.APPLICATION_JSON).content("{\"whatsapp\": false}"))
            .andExpect(status().isOk());

        mvc.perform(get("/api/v1/notifications/preferences").header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.canaux[?(@.canal == 'WHATSAPP')].accepte").value(false))
            .andExpect(jsonPath("$.canaux[?(@.canal == 'PUSH')].accepte").value(true))
            .andExpect(jsonPath("$.canaux[?(@.canal == 'IN_APP')].modifiable").value(false));
    }

    private void mvc_lireToutes() {
        try {
            mvc.perform(put("/api/v1/notifications/lire-toutes")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton))
                .andExpect(status().isNoContent());
        } catch (Exception echec) {
            throw new AssertionError("lecture de la boîte impossible", echec);
        }
    }
}
