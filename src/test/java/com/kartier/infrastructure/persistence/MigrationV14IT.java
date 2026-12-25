package com.kartier.infrastructure.persistence;

import com.kartier.support.AvecPostgresReel;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V14 appliquée à une base qui contient déjà des évaluations écrites avant #25, sans contrôle. Base neuve créée
 * dans le conteneur de test, migrée jusqu'à V13, peuplée comme le permettait l'ancien schéma, puis migrée en V14.
 *
 * <p>Vérifie qu'aucune évaluation n'est détruite (chacune est conservée ou archivée avec son motif), que la date de
 * révélation des évaluations conservées suit la règle de l'application, et que les nouvelles contraintes tiennent.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MigrationV14IT extends AvecPostgresReel {

    private static final LocalDateTime U = LocalDateTime.of(2026, 3, 1, 10, 0);

    @Autowired
    private JdbcTemplate conteneur;

    @Autowired
    private Environment environnement;

    private String base;
    private DriverManagerDataSource source;
    private JdbcTemplate jdbc;

    @BeforeEach
    void baseNeuve() {
        base = "migration_v14_" + UUID.randomUUID().toString().replace("-", "");
        conteneur.execute("CREATE DATABASE " + base);
        String url = environnement.getRequiredProperty("spring.datasource.url");
        source = new DriverManagerDataSource(url.substring(0, url.lastIndexOf('/') + 1) + base,
            environnement.getRequiredProperty("spring.datasource.username"),
            environnement.getRequiredProperty("spring.datasource.password"));
        jdbc = new JdbcTemplate(source);
    }

    @AfterEach
    void supprimerLaBase() {
        conteneur.execute("DROP DATABASE IF EXISTS " + base + " WITH (FORCE)");
    }

    @Test
    @DisplayName("évaluations antérieures : les valides sont conservées et datées, les autres archivées avec leur motif, aucune perdue")
    void donneesAnterieures() {
        migrerJusquA("13");
        UUID client = utilisateur("CLIENT");
        UUID prestataire = utilisateur("PRESTATAIRE");
        UUID tiers = utilisateur("CLIENT");

        // D1 : les deux ont noté dans le délai → révélées à la seconde note.
        UUID d1 = demande(client, prestataire, "TERMINEE", U);
        UUID e1 = evaluation(d1, client, prestataire, 5, U.plusHours(1));
        UUID e2 = evaluation(d1, prestataire, client, 4, U.plusHours(5));
        // D2 : client seul → révélée à l'échéance (clôture + 72 h).
        UUID d2 = demande(client, prestataire, "TERMINEE", U);
        UUID e3 = evaluation(d2, client, prestataire, 2, U.plusHours(1));
        // D3 : seconde note après l'échéance → la première à l'échéance, la seconde à sa propre date.
        UUID d3 = demande(client, prestataire, "TERMINEE", U);
        UUID e4 = evaluation(d3, client, prestataire, 3, U.plusHours(1));
        UUID e5 = evaluation(d3, prestataire, client, 1, U.plusHours(100));
        // D4 : note seule donnée hors délai → révélée dès sa date, jamais avant d'exister.
        UUID d4 = demande(client, prestataire, "TERMINEE", U);
        UUID e6 = evaluation(d4, client, prestataire, 4, U.plusHours(90));
        // Archivées.
        UUID sansDemande = evaluation(null, client, prestataire, 1, U);
        UUID sansDemandeBis = evaluation(null, client, prestataire, 1, U.plusMinutes(1));
        UUID nonTerminee = evaluation(demande(client, prestataire, "EN_COURS", U), client, prestataire, 1, U);
        UUID parUnTiers = evaluation(d2, tiers, prestataire, 1, U.plusHours(2));
        UUID mauvaisEvalue = evaluation(d2, prestataire, tiers, 1, U.plusHours(2));
        UUID surSoiMeme = evaluation(demande(client, client, "TERMINEE", U), client, client, 5, U.plusHours(1));

        migrerJusquA("14");

        assertThat(datesDeRevelation()).isEqualTo(Map.of(
            e1, U.plusHours(5),
            e2, U.plusHours(5),
            e3, U.plusHours(72),
            e4, U.plusHours(72),
            e5, U.plusHours(100),
            e6, U.plusHours(90)));
        assertThat(motifsArchives()).isEqualTo(Map.of(
            sansDemande, "SANS_DEMANDE",
            sansDemandeBis, "SANS_DEMANDE",
            nonTerminee, "DEMANDE_NON_TERMINEE",
            parUnTiers, "EVALUATEUR_NON_PARTICIPANT",
            mauvaisEvalue, "EVALUE_NON_AUTRE_PARTIE",
            surSoiMeme, "EVALUE_NON_AUTRE_PARTIE"));
        assertThat(jdbc.queryForMap("SELECT demande_id, evaluateur_id, evalue_id, note, created_at FROM evaluations_archivees WHERE id = ?", parUnTiers))
            .containsEntry("demande_id", d2)
            .containsEntry("evaluateur_id", tiers)
            .containsEntry("evalue_id", prestataire)
            .containsEntry("note", 1)
            .containsEntry("created_at", Timestamp.valueOf(U.plusHours(2)));
    }

    @Test
    @DisplayName("après V14 : demande obligatoire, une note par participant et par demande, pas de note sur soi-même")
    void contraintes() {
        migrerJusquA("14");
        UUID client = utilisateur("CLIENT");
        UUID prestataire = utilisateur("PRESTATAIRE");
        UUID demande = demande(client, prestataire, "TERMINEE", U);
        evaluationRevelee(demande, client, prestataire);

        assertThatThrownBy(() -> evaluationRevelee(demande, client, prestataire))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("uk_evaluations_demande_evaluateur");
        assertThatThrownBy(() -> evaluationRevelee(null, prestataire, client))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> evaluationRevelee(demande, prestataire, prestataire))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("ck_evaluations_pas_soi_meme");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO evaluations (demande_id, evaluateur_id, evalue_id, note) VALUES (?, ?, ?, 3)",
            demande, prestataire, client))
            .as("revealed_at obligatoire")
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void migrerJusquA(String version) {
        Flyway.configure().dataSource(source).locations("classpath:db/migration").target(version).load().migrate();
    }

    private Map<UUID, LocalDateTime> datesDeRevelation() {
        return jdbc.queryForList("SELECT id, revealed_at FROM evaluations").stream()
            .collect(Collectors.toMap(ligne -> (UUID) ligne.get("id"), ligne -> ((Timestamp) ligne.get("revealed_at")).toLocalDateTime()));
    }

    private Map<UUID, String> motifsArchives() {
        return jdbc.queryForList("SELECT id, motif FROM evaluations_archivees").stream()
            .collect(Collectors.toMap(ligne -> (UUID) ligne.get("id"), ligne -> (String) ligne.get("motif")));
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    private UUID demande(UUID client, UUID prestataire, String statut, LocalDateTime miseAJour) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            id, client, prestataire, "PLOMBERIE", "Fuite", statut, miseAJour);
        return id;
    }

    /** Évaluation dans le schéma d'avant V14 (pas de revealed_at). */
    private UUID evaluation(UUID demande, UUID evaluateur, UUID evalue, int note, LocalDateTime creee) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO evaluations (id, demande_id, evaluateur_id, evalue_id, note, created_at) VALUES (?, ?, ?, ?, ?, ?)",
            id, demande, evaluateur, evalue, note, creee);
        return id;
    }

    private void evaluationRevelee(UUID demande, UUID evaluateur, UUID evalue) {
        jdbc.update("INSERT INTO evaluations (demande_id, evaluateur_id, evalue_id, note, revealed_at) VALUES (?, ?, ?, 3, ?)",
            demande, evaluateur, evalue, U);
    }
}
