package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.CanalNotificationPort.Envoye;
import com.kartier.application.port.out.CanalNotificationPort.Indisponible;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.EtatEscalade;
import com.kartier.domain.model.notification.PreferencesNotification;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.TransactionsConcurrentes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code EscaladeNotificationPersistenceAdapter} sur PostgreSQL réel, migrations Flyway jouées (V29 comprise). Ce
 * qu'un faux ne peut pas prouver : que la clé primaire (notification, canal) départage bien <strong>deux
 * transactions réellement concurrentes</strong> — la seconde, bloquée sur un verrou par la première, se voit refuser
 * la réservation au lieu d'envoyer un doublon —, que les contraintes de V29 refusent les états incohérents, et que la
 * file d'escalade écarte les notifications lues comme celles qui sont hors de la fenêtre.
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({EscaladeNotificationPersistenceAdapter.class, PreferencesNotificationPersistenceAdapter.class,
    EscaladeNotificationPersistenceAdapterIT.HorlogeFixe.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EscaladeNotificationPersistenceAdapterIT extends AvecPostgresReel {

    /**
     * À la microseconde exacte, sans fraction plus fine : une TIMESTAMP PostgreSQL <b>arrondit</b> au lieu de
     * tronquer (mesuré : 123 456 789 ns devient .123457), et l'arrondi n'est pas ce que ce test établit.
     */
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0, 0, 123_456_000);

    /** Horloge de l'adapter des préférences : ce test ne porte pas sur l'heure. */
    @org.springframework.boot.test.context.TestConfiguration
    static class HorlogeFixe {
        @org.springframework.context.annotation.Bean
        Clock horloge() {
                return Clock.fixed(T0.withNano(0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        }
    }

    @Autowired
    private EscaladeNotificationPersistenceAdapter adapter;

    @Autowired
    private PreferencesNotificationPersistenceAdapter preferences;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private final List<UUID> comptesCrees = new ArrayList<>();
    private UUID destinataire;

    @BeforeEach
    void donnees() {
        transaction = new TransactionTemplate(transactionManager);
        destinataire = utilisateur();
    }

    /**
     * Le conteneur PostgreSQL est partagé par toutes les classes d'IT, sans remise à zéro : les comptes laissés ici
     * alimenteraient la liste d'administration qu'un autre parcours mesure. Chaque test efface ce qu'il a créé, dans
     * l'ordre qu'imposent les clés étrangères.
     */
    @AfterEach
    void effacerCeQueCeTestACree() {
        for (UUID compte : comptesCrees) {
            jdbc.update("DELETE FROM notification_envois WHERE notification_id IN "
                + "(SELECT id FROM notifications WHERE user_id = ?)", compte);
        }
        for (UUID compte : comptesCrees) {
            jdbc.update("DELETE FROM notifications WHERE user_id = ?", compte);
            jdbc.update("DELETE FROM notification_canaux_refuses WHERE utilisateur_id = ?", compte);
        }
        for (UUID compte : comptesCrees) {
            jdbc.update("DELETE FROM users WHERE id = ?", compte);
        }
        comptesCrees.clear();
    }

    @Test
    @DisplayName("état d'une notification vierge : non ouverte, aucun canal tenté, préférences par défaut")
    void etatVierge() {
        UUID notification = notification(T0, null);

        EtatEscalade etat = adapter.etat(notification).orElseThrow();

        assertThat(etat.notificationId()).isEqualTo(notification);
        assertThat(etat.destinataireId()).isEqualTo(destinataire);
        assertThat(etat.ouverte()).isFalse();
        assertThat(etat.canauxTentes()).isEmpty();
        assertThat(etat.preferences().refuses()).isEmpty();
        assertThat(adapter.etat(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("les préférences du destinataire sont jointes à son état d'escalade")
    void etatAvecPreferences() {
        UUID notification = notification(T0, null);
        dansUneTransaction(() -> preferences.enregistrer(PreferencesNotification.parDefaut(destinataire)
            .avec(CanalNotification.SMS, false)));

        EtatEscalade etat = adapter.etat(notification).orElseThrow();

        assertThat(etat.preferences().accepte(CanalNotification.SMS)).isFalse();
        assertThat(etat.preferences().accepte(CanalNotification.PUSH)).isTrue();
    }

    @Test
    @DisplayName("réserver puis noter l'issue : la tentative est tracée une fois, avec son issue")
    void reserverPuisNoter() {
        UUID notification = notification(T0, null);

        boolean reservee = dansUneTransaction(() -> adapter.reserver(notification, CanalNotification.PUSH, T0));
        dansUneTransaction(() -> {
            adapter.noterIssue(notification, CanalNotification.PUSH, new Envoye("ref-push-1"));
            return null;
        });

        assertThat(reservee).isTrue();
        assertThat(adapter.etat(notification).orElseThrow().canauxTentes()).containsExactly(CanalNotification.PUSH);
        assertThat(jdbc.queryForMap("SELECT canal, issue, detail FROM notification_envois WHERE notification_id = ?",
            notification)).containsEntry("canal", "PUSH").containsEntry("issue", "ENVOYE")
            .containsEntry("detail", "ref-push-1");
    }

    @Test
    @DisplayName("une seconde réservation du même canal est refusée : la première reste, rien n'est écrasé")
    void secondeReservationRefusee() {
        UUID notification = notification(T0, null);
        dansUneTransaction(() -> adapter.reserver(notification, CanalNotification.PUSH, T0));
        dansUneTransaction(() -> {
            adapter.noterIssue(notification, CanalNotification.PUSH, new Envoye("ref-1"));
            return null;
        });

        boolean seconde = dansUneTransaction(() -> adapter.reserver(notification, CanalNotification.PUSH, T0.plusMinutes(5)));

        assertThat(seconde).isFalse();
        assertThat(jdbc.queryForObject("SELECT detail FROM notification_envois WHERE notification_id = ? AND canal = 'PUSH'",
            String.class, notification)).isEqualTo("ref-1");
    }

    /**
     * Le cœur de l'idempotence : deux instances de l'application escaladant la même notification au même instant. La
     * seconde est réellement bloquée sur le verrou de la première avant que celle-ci ne valide, puis se voit refuser
     * la réservation — donc n'envoie rien. Sans cette preuve, le test ne dirait que le cas séquentiel.
     */
    @Test
    @DisplayName("concurrence réelle : une réservation bloquée par une autre échoue au lieu d'envoyer un doublon")
    void reservationsConcurrentes() throws Exception {
        UUID notification = notification(T0, null);

        Throwable echec = concurrentes().jouer(
            () -> adapter.reserver(notification, CanalNotification.PUSH, T0),
            () -> adapter.reserver(notification, CanalNotification.PUSH, T0.plusSeconds(1)));

        // La seconde n'a pas levé : elle a appris, par false, que la première s'en chargeait.
        assertThat(echec).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_envois WHERE notification_id = ?",
            Long.class, notification)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT tente_le FROM notification_envois WHERE notification_id = ?",
            Timestamp.class, notification).toLocalDateTime())
            .as("la première réservation est celle qui reste")
            .isEqualTo(T0);
    }

    @Test
    @DisplayName("file d'escalade : les non lues de la fenêtre, la plus ancienne d'abord")
    void fileDEscalade() {
        UUID ancienne = notification(T0.minusMinutes(90), null);
        UUID recente = notification(T0.minusMinutes(5), null);
        UUID lue = notification(T0.minusMinutes(30), T0.minusMinutes(20));
        UUID horsFenetre = notification(T0.minus(CanalNotification.FENETRE_D_ESCALADE).minusMinutes(1), null);

        List<UUID> file = adapter.aEscalader(T0, 50);

        assertThat(file).containsSubsequence(ancienne, recente).doesNotContain(lue, horsFenetre);
    }

    @Test
    @DisplayName("file d'escalade : une notification dont tous les canaux sont tentés en sort")
    void fileSansLesCascadesEpuisees() {
        UUID epuisee = notification(T0.minusMinutes(90), null);
        for (CanalNotification canal : CanalNotification.escalades()) {
            dansUneTransaction(() -> adapter.reserver(epuisee, canal, T0.minusMinutes(60)));
        }
        UUID enCours = notification(T0.minusMinutes(80), null);
        dansUneTransaction(() -> adapter.reserver(enCours, CanalNotification.PUSH, T0.minusMinutes(80)));

        List<UUID> file = adapter.aEscalader(T0, 50);

        assertThat(file).contains(enCours).doesNotContain(epuisee);
    }

    @Test
    @DisplayName("file d'escalade : le lot est respecté")
    void lotRespecte() {
        for (int i = 5; i > 0; i--) {
            notification(T0.minusMinutes(i), null);
        }

        assertThat(adapter.aEscalader(T0, 2)).hasSize(2);
    }

    @Test
    @DisplayName("le message transmis au canal porte le texte de la notification et son identifiant")
    void messageTransmis() {
        UUID notification = notification(T0, null);

        assertThat(adapter.message(notification)).get().satisfies(message -> {
            assertThat(message.notificationId()).isEqualTo(notification);
            assertThat(message.destinataireId()).isEqualTo(destinataire);
            assertThat(message.titre()).isEqualTo("Titre");
            assertThat(message.message()).isEqualTo("Message");
        });
        assertThat(adapter.message(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("un détail plus long que la colonne est tronqué plutôt que de faire échouer l'enregistrement")
    void detailTronque() {
        UUID notification = notification(T0, null);
        dansUneTransaction(() -> adapter.reserver(notification, CanalNotification.SMS, T0));

        dansUneTransaction(() -> {
            adapter.noterIssue(notification, CanalNotification.SMS, new Indisponible("x".repeat(500)));
            return null;
        });

        assertThat(jdbc.queryForObject("SELECT LENGTH(detail) FROM notification_envois WHERE notification_id = ?",
            Integer.class, notification)).isEqualTo(300);
    }

    @Test
    @DisplayName("V29 : une notification lue sans date d'ouverture est refusée par la base")
    void lueSansDateRefusee() {
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO notifications (id, user_id, titre, message, lue) VALUES (?, ?, 'T', 'M', TRUE)",
            UUID.randomUUID(), destinataire))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("V29 : la boîte de réception n'est ni un canal d'envoi ni un canal refusable")
    void inAppRefuseParLaBase() {
        UUID notification = notification(T0, null);

        assertThatThrownBy(() -> jdbc.update("INSERT INTO notification_envois (notification_id, canal, tente_le) "
            + "VALUES (?, 'IN_APP', ?)", notification, Timestamp.valueOf(T0.withNano(0))))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO notification_canaux_refuses (utilisateur_id, canal) "
            + "VALUES (?, 'IN_APP')", destinataire))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("les refus sont remplacés en bloc : réaccepter un canal efface sa ligne")
    void refusRemplacesEnBloc() {
        dansUneTransaction(() -> preferences.enregistrer(PreferencesNotification.parDefaut(destinataire)
            .avec(CanalNotification.SMS, false).avec(CanalNotification.PUSH, false)));

        dansUneTransaction(() -> preferences.enregistrer(PreferencesNotification.parDefaut(destinataire)
            .avec(CanalNotification.SMS, false)));

        assertThat(preferences.findByUtilisateurId(destinataire)).get()
            .extracting(PreferencesNotification::refuses)
            .isEqualTo(java.util.Set.of(CanalNotification.SMS));
    }

    @Test
    @DisplayName("sans aucun refus enregistré, l'utilisateur n'a pas de ligne : l'appelant en déduit le défaut")
    void aucunRefusAucuneLigne() {
        dansUneTransaction(() -> preferences.enregistrer(PreferencesNotification.parDefaut(destinataire)
            .avec(CanalNotification.SMS, false)));

        dansUneTransaction(() -> preferences.enregistrer(PreferencesNotification.parDefaut(destinataire)));

        assertThat(preferences.findByUtilisateurId(destinataire)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_canaux_refuses WHERE utilisateur_id = ?",
            Long.class, destinataire)).isZero();
    }

    private UUID notification(LocalDateTime creeeLe, LocalDateTime lueLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO notifications (id, user_id, titre, message, lue, lue_le, created_at) "
                + "VALUES (?, ?, 'Titre', 'Message', ?, ?, ?)",
            id, destinataire, lueLe != null, lueLe == null ? null : Timestamp.valueOf(lueLe),
            Timestamp.valueOf(creeeLe));
        return id;
    }

    private <T> T dansUneTransaction(Supplier<T> ecriture) {
        return transaction.execute(statut -> ecriture.get());
    }

    private TransactionsConcurrentes concurrentes() {
        return new TransactionsConcurrentes(transaction, jdbc);
    }

    private UUID utilisateur() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, 'CLIENT')",
            id, "Utilisateur", id + "@example.test", "!aucune-connexion");
        comptesCrees.add(id);
        return id;
    }
}
