package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.support.AvecPostgresReel;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Boîte de réception par pages sur PostgreSQL réel (#32, ADR 0013) : la notification la plus récente d'abord, dates égales
 * départagées par l'identifiant dans l'ordre de PostgreSQL ; en suivant les curseurs, chaque notification une fois, jamais
 * celles d'un autre destinataire ; <b>une</b> instruction SQL par page, la première comme les suivantes.
 */
@DataJpaTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(NotificationsRecuesPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class NotificationsRecuesPersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T = LocalDateTime.of(2026, 11, 4, 8, 0, 0, 321_000_000);

    @Autowired
    private NotificationsRecuesPersistenceAdapter boite;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private TransactionTemplate lectureSeule;

    @BeforeEach
    void transaction() {
        lectureSeule = new TransactionTemplate(transactionManager);
        lectureSeule.setReadOnly(true);
    }

    @Test
    @DisplayName("en suivant les curseurs : chaque notification une fois, ordre (date, identifiant) décroissant, une instruction par page")
    void parPages() {
        UUID moi = compte();
        UUID autre = compte();
        notification(moi, T.minusDays(1), true);
        for (int i = 0; i < 3; i++) {
            notification(moi, T, i % 2 == 0);
        }
        notification(moi, T.plusDays(1), false);
        notification(autre, T, false);
        List<UUID> oracle = jdbc.queryForList(
            "SELECT id FROM notifications WHERE user_id = ? ORDER BY created_at DESC, id DESC", UUID.class, moi);

        List<Long> instructions = new ArrayList<>();
        List<Integer> tailles = new ArrayList<>();
        List<UUID> lues = new ArrayList<>();
        Pagination pagination = new Pagination(2, null);
        for (int garde = 0; garde < 10; garde++) {
            Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
            statistiques.clear();
            Pagination courante = pagination;
            Tranche<NotificationRecue> page = lectureSeule.execute(statut -> boite.findByDestinataire(moi, courante));
            instructions.add(statistiques.getPrepareStatementCount());
            tailles.add(page.elements().size());
            page.elements().forEach(n -> lues.add(n.id()));
            if (page.curseurSuivant().isEmpty()) {
                break;
            }
            pagination = new Pagination(2, page.suivant());
        }

        assertThat(tailles).containsExactly(2, 2, 1);
        assertThat(instructions).containsOnly(1L);
        assertThat(lues).as("ni doublon, ni oubli, ni notification d'autrui").isEqualTo(oracle);
    }

    @Test
    @DisplayName("première page : chaque champ relu ; page exactement pleine : dernière ; destinataire sans notification : page vide")
    void bornes() {
        UUID moi = compte();
        UUID vide = compte();
        UUID recente = notification(moi, T.plusHours(1), false);
        notification(moi, T, true);

        Tranche<NotificationRecue> pleine = lectureSeule.execute(statut -> boite.findByDestinataire(moi, new Pagination(2, null)));
        Tranche<NotificationRecue> aucune = lectureSeule.execute(statut -> boite.findByDestinataire(vide, Pagination.premiere()));

        assertThat(pleine.elements()).hasSize(2);
        assertThat(pleine.curseurSuivant()).isEmpty();
        assertThat(pleine.elements().get(0)).isEqualTo(new NotificationRecue(recente, "Avis", "Message de test", false,
            T.plusHours(1)));
        assertThat(aucune.elements()).isEmpty();
        assertThat(aucune.curseurSuivant()).isEmpty();
    }

    private UUID compte() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, 'x', 'CLIENT')",
            id, "Destinataire", id + "@example.test");
        return id;
    }

    private UUID notification(UUID destinataire, LocalDateTime creee, boolean lue) {
        UUID id = UUID.randomUUID();
        // lue et lue_le vont ensemble depuis V29 (#39) : la contrainte ck_notification_lue refuse l'une sans l'autre.
        jdbc.update("INSERT INTO notifications (id, user_id, titre, message, lue, lue_le, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            id, destinataire, "Avis", "Message de test", lue, lue ? Timestamp.valueOf(creee.plusMinutes(1)) : null,
            Timestamp.valueOf(creee));
        return id;
    }
}
