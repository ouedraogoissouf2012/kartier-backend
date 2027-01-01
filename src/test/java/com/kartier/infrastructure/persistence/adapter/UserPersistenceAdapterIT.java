package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.User;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.mapper.UserPersistenceMapperImpl;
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
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Liste des comptes de l'administration par pages sur PostgreSQL réel (#32, ADR 0013) : l'inscription la plus récente
 * d'abord, dates égales départagées par l'identifiant ; une instruction SQL par page. La table est partagée par tous les
 * tests : les comptes de ce test sont inscrits un jour lointain du passé, et la lecture part d'une position juste après
 * ce jour, ce que permet le curseur.
 */
@DataJpaTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({UserPersistenceAdapter.class, UserPersistenceMapperImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UserPersistenceAdapterIT extends AvecPostgresReel {

    @Autowired
    private UserPersistenceAdapter utilisateurs;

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
    @DisplayName("en suivant les curseurs : chaque compte une fois, inscription (puis identifiant) décroissante, une instruction par page")
    void parPages() {
        LocalDateTime jour = LocalDateTime.of(1983, 6, 1, 12, 0, 0, 125_000_000);
        for (int i = 0; i < 3; i++) {
            inscrire(jour);
        }
        inscrire(jour.minusHours(2));
        List<UUID> oracle = jdbc.queryForList("""
            SELECT id FROM users WHERE created_at BETWEEN ? AND ? ORDER BY created_at DESC, id DESC""",
            UUID.class, Timestamp.valueOf(jour.minusHours(2)), Timestamp.valueOf(jour));
        Curseur apresMonJour = new Curseur(jour.toLocalDate().plusDays(1).atStartOfDay(), new UUID(-1, -1));

        Mesure<Tranche<User>> page1 = mesurer(() -> utilisateurs.findAll(new Pagination(2, apresMonJour)));
        Mesure<Tranche<User>> page2 = mesurer(() -> utilisateurs.findAll(new Pagination(2, page1.resultat().suivant())));
        List<UUID> lus = new ArrayList<>(page1.resultat().elements().stream().map(User::getId).toList());
        lus.addAll(page2.resultat().elements().stream().map(User::getId).toList());

        assertThat(oracle).hasSize(4);
        assertThat(lus).as("ni doublon ni oubli, dans l'ordre de PostgreSQL").isEqualTo(oracle);
        assertThat(page1.instructions()).isEqualTo(1);
        assertThat(page2.instructions()).isEqualTo(1);
    }

    @Test
    @DisplayName("première page : les inscriptions les plus récentes, exactement celles de la requête équivalente ; une instruction")
    void premierePage() {
        inscrire(LocalDateTime.of(1983, 6, 2, 9, 0));
        List<UUID> oracle = jdbc.queryForList("SELECT id FROM users ORDER BY created_at DESC, id DESC LIMIT 3", UUID.class);

        Mesure<Tranche<User>> page = mesurer(() -> utilisateurs.findAll(new Pagination(3, null)));

        assertThat(page.resultat().elements()).extracting(User::getId).isEqualTo(oracle);
        assertThat(page.instructions()).isEqualTo(1);
    }

    private <T> Mesure<T> mesurer(Supplier<T> lecture) {
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistiques.clear();
        T resultat = lectureSeule.execute(statut -> lecture.get());
        return new Mesure<>(resultat, statistiques.getPrepareStatementCount());
    }

    private void inscrire(LocalDateTime le) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role, created_at) VALUES (?, ?, ?, 'x', 'CLIENT', ?)",
            id, "Inscrit " + id.toString().substring(0, 8), id + "@example.test", Timestamp.valueOf(le));
    }

    private record Mesure<T>(T resultat, long instructions) {
    }
}
