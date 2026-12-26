package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.Evaluation;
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
 * Évaluations du profil public sur PostgreSQL réel (#31) : les évaluations reçues et révélées (#7) et le nom de chaque
 * évaluateur, en <b>une seule instruction SQL</b>, quel que soit le nombre d'évaluateurs. Avant #31, chaque évaluation lue
 * déclenchait une lecture de son évaluateur.
 *
 * <p>Le nombre d'instructions est celui que Hibernate prépare ({@link Statistics#getPrepareStatementCount()}), dans une
 * transaction en lecture seule comme celle du use case du profil. Chaque évaluateur est distinct.
 */
@DataJpaTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ProfilePersistenceAdapter.class, UserPersistenceMapperImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProfilePersistenceAdapterIT extends AvecPostgresReel {

    /** Instant de lecture ; la partie fractionnaire vérifie l'aller-retour à la microseconde. */
    private static final LocalDateTime T = LocalDateTime.of(2026, 11, 4, 10, 0, 0, 250_000_000);

    @Autowired
    private ProfilePersistenceAdapter profils;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private TransactionTemplate lectureSeule;
    private UUID prestataire;

    @BeforeEach
    void donnees() {
        lectureSeule = new TransactionTemplate(transactionManager);
        lectureSeule.setReadOnly(true);
        prestataire = compte("PRESTATAIRE", "Yao Plombier");
    }

    @Test
    @DisplayName("évaluations révélées du profil : une instruction, avec 1 comme avec 4 évaluateurs ; nom de chacun, la plus récente d'abord")
    void evaluationsAvecLeNomDeChaqueEvaluateur() {
        List<Evaluation> attendues = new ArrayList<>();
        attendues.add(0, note("Awa Kouassi", 5, 1, T.minusDays(3)));

        Mesure<List<Evaluation>> une = mesurer(() -> profils.findEvaluationsReveleesByEvalue(prestataire, T));

        attendues.add(0, note("Moussa Traoré", 4, 2, T.minusDays(2)));
        attendues.add(0, note("Fanta Diabaté", 2, 3, T));
        attendues.add(0, note("Éric N'Guessan", 3, 4, T.minusHours(1)));
        note("Bintou Koné", 1, 5, T.plusNanos(1_000));
        Mesure<List<Evaluation>> quatre = mesurer(() -> profils.findEvaluationsReveleesByEvalue(prestataire, T));

        assertThat(une.instructions()).isEqualTo(1);
        assertThat(quatre.instructions()).as("une seule instruction pour 4 évaluateurs").isEqualTo(1);
        assertThat(quatre.resultat()).as("révélées à l'instant de lecture, borne comprise ; la note encore cachée est absente")
            .usingRecursiveFieldByFieldElementComparator().containsExactlyElementsOf(attendues);
    }

    private <T> Mesure<T> mesurer(Supplier<T> lecture) {
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistiques.clear();
        T resultat = lectureSeule.execute(statut -> lecture.get());
        return new Mesure<>(resultat, statistiques.getPrepareStatementCount());
    }

    private UUID compte(String role, String nom) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, 'x', ?)",
            id, nom, id + "@example.test", role);
        return id;
    }

    /**
     * Note d'un nouveau client sur sa demande terminée avec le prestataire, donnée {@code rang} heures après T - 10 jours
     * (plus le rang est grand, plus elle est récente) et révélée à {@code revelee}.
     */
    private Evaluation note(String evaluateurNom, int note, int rang, LocalDateTime revelee) {
        UUID evaluateur = compte("CLIENT", evaluateurNom);
        UUID demande = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) VALUES (?, ?, ?, 'PLOMBERIE', 'Fuite', 'TERMINEE')",
            demande, evaluateur, prestataire);
        UUID id = UUID.randomUUID();
        LocalDateTime donnee = T.minusDays(10).plusHours(rang);
        jdbc.update("""
            INSERT INTO evaluations (id, demande_id, evaluateur_id, evalue_id, note, commentaire, created_at, revealed_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
            id, demande, evaluateur, prestataire, (short) note, "Commentaire " + rang,
            Timestamp.valueOf(donnee), Timestamp.valueOf(revelee));
        return Evaluation.builder()
            .id(id).demandeId(demande)
            .evaluateurId(evaluateur).evaluateurNom(evaluateurNom)
            .evalueId(prestataire)
            .note(note).commentaire("Commentaire " + rang)
            .createdAt(donnee).revealedAt(revelee)
            .build();
    }

    private record Mesure<T>(T resultat, long instructions) {
    }
}
