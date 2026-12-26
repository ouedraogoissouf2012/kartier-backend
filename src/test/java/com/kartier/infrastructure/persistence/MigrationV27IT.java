package com.kartier.infrastructure.persistence;

import com.kartier.domain.vo.Tarif;
import com.kartier.support.AvecPostgresReel;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V27 (#33, ADR 0014) appliquée à une base qui contient déjà des valeurs écrites sans contrôle : base neuve créée dans le
 * conteneur de test, migrée jusqu'à la version précédente, peuplée comme le permettait l'ancien schéma (tarifs négatifs,
 * décimaux, démesurés ; coordonnées seules, hors bornes, NaN, ±Infinity ; quartier invalide), puis migrée en V27.
 *
 * <p>Vérifie que la migration n'échoue jamais sur ces données, que chaque valeur corrigée est archivée avec son origine
 * et son motif, que les valeurs valides sont intactes, et que les contraintes posées tiennent ensuite, aux mêmes bornes
 * que le domaine ({@link Tarif}, {@code GeoLocation}).
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MigrationV27IT extends AvecPostgresReel {

    private static final LocalDateTime U = LocalDateTime.of(2026, 3, 1, 10, 0, 0, 123_456_000);

    @Autowired
    private JdbcTemplate conteneur;

    @Autowired
    private Environment environnement;

    private String base;
    private JdbcTemplate jdbc;
    private DriverManagerDataSource source;

    @BeforeEach
    void baseNeuve() {
        base = "migration_v27_" + UUID.randomUUID().toString().replace("-", "");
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
    @DisplayName("tarifs antérieurs : valides intacts ; décimaux arrondis au franc ; nuls, négatifs, démesurés ou NaN : prix à discuter ; tous archivés")
    void tarifsAnterieurs() {
        migrerJusquAvantV27();
        UUID prestataire = prestataire(quartier(5.32, -4.02, 2.0));
        Map<String, UUID> services = new HashMap<>();
        for (String tarif : new String[] {"15000.00", "1.00", "10000000.00", "12500.50", "12500.49", "1.40", "9999999.50",
            "0.00", "0.50", "0.99", "-5.00", "10000000.01", "10000001.00", "99999999.99", "NaN"}) {
            services.put(tarif, service(prestataire, tarif));
        }
        UUID sansTarif = service(prestataire, null);

        migrerJusquA("27");

        assertThat(jdbc.queryForObject("SELECT data_type FROM information_schema.columns "
            + "WHERE table_name = 'services_offerts' AND column_name = 'tarif'", String.class)).isEqualTo("bigint");
        Map<UUID, Long> tarifs = new HashMap<>();
        jdbc.query("SELECT id, tarif FROM services_offerts", ligne -> {
            tarifs.put((UUID) ligne.getObject("id"), (Long) ligne.getObject("tarif"));
        });
        assertThat(tarifs).containsEntry(services.get("15000.00"), 15_000L)
            .containsEntry(services.get("1.00"), 1L)
            .containsEntry(services.get("10000000.00"), 10_000_000L)
            .containsEntry(services.get("12500.50"), 12_501L)
            .containsEntry(services.get("12500.49"), 12_500L)
            .containsEntry(services.get("1.40"), 1L)
            .containsEntry(services.get("9999999.50"), 10_000_000L)
            .containsEntry(sansTarif, null);
        for (String horsBornes : new String[] {"0.00", "0.50", "0.99", "-5.00", "10000000.01", "10000001.00", "99999999.99", "NaN"}) {
            assertThat(tarifs).as("tarif %s", horsBornes).containsEntry(services.get(horsBornes), null);
        }

        Map<UUID, String> motifs = new HashMap<>();
        jdbc.query("SELECT service_id, motif FROM services_tarifs_corriges", ligne -> {
            motifs.put((UUID) ligne.getObject("service_id"), ligne.getString("motif"));
        });
        assertThat(motifs).hasSize(12)
            .containsEntry(services.get("12500.50"), "DECIMALES_ARRONDIES")
            .containsEntry(services.get("12500.49"), "DECIMALES_ARRONDIES")
            .containsEntry(services.get("1.40"), "DECIMALES_ARRONDIES")
            .containsEntry(services.get("9999999.50"), "DECIMALES_ARRONDIES")
            .containsEntry(services.get("0.50"), "HORS_BORNES")
            .containsEntry(services.get("NaN"), "HORS_BORNES")
            .doesNotContainKeys(services.get("15000.00"), services.get("1.00"), services.get("10000000.00"), sansTarif);
        assertThat(jdbc.queryForMap("SELECT tarif_origine, tarif_corrige FROM services_tarifs_corriges WHERE service_id = ?",
            services.get("12500.50")))
            .containsEntry("tarif_origine", new BigDecimal("12500.50"))
            .containsEntry("tarif_corrige", 12_501L);
        assertThat(jdbc.queryForMap("SELECT tarif_origine, tarif_corrige FROM services_tarifs_corriges WHERE service_id = ?",
            services.get("-5.00")))
            .containsEntry("tarif_origine", new BigDecimal("-5.00"))
            .containsEntry("tarif_corrige", null);
    }

    @Test
    @DisplayName("positions antérieures : valides et absentes intactes ; seules, non finies ou hors bornes : écartées et archivées, date de mise à jour intacte")
    void positionsAnterieures() {
        migrerJusquAvantV27();
        UUID client = utilisateur("CLIENT", null);
        UUID valide = demande(client, "5.35", "-3.98");
        UUID poleSud = demande(client, "-90", "-180");
        UUID poleNord = demande(client, "90", "180");
        UUID sansPosition = demande(client, null, null);
        UUID latitudeSeule = demande(client, "5.35", null);
        UUID longitudeSeule = demande(client, null, "-3.98");
        UUID latitudeNaN = demande(client, "NaN", "-3.98");
        UUID longitudeInfinie = demande(client, "5.35", "Infinity");
        UUID latitudeMoinsInfinie = demande(client, "-Infinity", "0");
        UUID latitudeAuDela = demande(client, "90.000001", "0");
        UUID longitudeAuDela = demande(client, "0", "-180.000001");
        UUID latitudeLointaine = demande(client, "1000", "1000");

        migrerJusquA("27");

        assertThat(position(valide)).containsExactly(5.35, -3.98);
        assertThat(position(poleSud)).containsExactly(-90.0, -180.0);
        assertThat(position(poleNord)).containsExactly(90.0, 180.0);
        for (UUID ecartee : new UUID[] {sansPosition, latitudeSeule, longitudeSeule, latitudeNaN, longitudeInfinie,
            latitudeMoinsInfinie, latitudeAuDela, longitudeAuDela, latitudeLointaine}) {
            assertThat(position(ecartee)).as("demande %s", ecartee).containsExactly(null, null);
        }
        Map<UUID, String> motifs = new HashMap<>();
        jdbc.query("SELECT demande_id, motif FROM demandes_positions_ecartees", ligne -> {
            motifs.put((UUID) ligne.getObject("demande_id"), ligne.getString("motif"));
        });
        assertThat(motifs).isEqualTo(Map.of(
            latitudeSeule, "COORDONNEE_SEULE",
            longitudeSeule, "COORDONNEE_SEULE",
            latitudeNaN, "NON_FINIE",
            longitudeInfinie, "NON_FINIE",
            latitudeMoinsInfinie, "NON_FINIE",
            latitudeAuDela, "HORS_BORNES",
            longitudeAuDela, "HORS_BORNES",
            latitudeLointaine, "HORS_BORNES"));
        Map<String, Object> archive = jdbc.queryForMap(
            "SELECT latitude, longitude FROM demandes_positions_ecartees WHERE demande_id = ?", latitudeNaN);
        assertThat((Double) archive.get("latitude")).isNaN();
        assertThat(archive.get("longitude")).isEqualTo(-3.98);
        assertThat(jdbc.queryForMap("SELECT latitude, longitude FROM demandes_positions_ecartees WHERE demande_id = ?",
            latitudeSeule)).containsEntry("latitude", 5.35).containsEntry("longitude", null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM demandes WHERE updated_at <> ?", Long.class, U))
            .as("une correction de la migration n'est pas une mise à jour de la demande").isZero();
    }

    @Test
    @DisplayName("après V27 : tarif de 1 à 10 000 000 (bornes du domaine), position complète et dans les bornes, NaN et ±Infinity refusés")
    void contraintes() {
        migrerJusquA("27");
        UUID prestataire = prestataire(quartier(5.32, -4.02, 2.0));
        UUID client = utilisateur("CLIENT", null);

        assertThatCode(() -> service(prestataire, String.valueOf(Tarif.MIN_XOF))).doesNotThrowAnyException();
        assertThatCode(() -> service(prestataire, String.valueOf(Tarif.MAX_XOF))).doesNotThrowAnyException();
        assertThatCode(() -> service(prestataire, null)).doesNotThrowAnyException();
        for (String tarif : new String[] {String.valueOf(Tarif.MIN_XOF - 1), String.valueOf(Tarif.MAX_XOF + 1), "-1"}) {
            assertThatThrownBy(() -> service(prestataire, tarif)).as("tarif %s", tarif)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_services_offerts_tarif");
        }

        assertThatCode(() -> demande(client, "90", "180")).doesNotThrowAnyException();
        assertThatCode(() -> demande(client, "-90", "-180")).doesNotThrowAnyException();
        assertThatCode(() -> demande(client, null, null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> demande(client, "5.35", null)).hasMessageContaining("ck_demandes_position_complete");
        assertThatThrownBy(() -> demande(client, null, "-3.98")).hasMessageContaining("ck_demandes_position_complete");
        for (String latitude : new String[] {"90.000001", "-90.000001", "NaN", "Infinity", "-Infinity"}) {
            assertThatThrownBy(() -> demande(client, latitude, "0")).as("latitude %s", latitude)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_demandes_latitude");
        }
        for (String longitude : new String[] {"180.000001", "-180.000001", "NaN", "Infinity", "-Infinity"}) {
            assertThatThrownBy(() -> demande(client, "0", longitude)).as("longitude %s", longitude)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_demandes_longitude");
        }
    }

    @ParameterizedTest(name = "quartier ({0}, {1}), rayon {2} : {3}")
    @CsvSource({
        "91, 0, 2, ck_quartiers_latitude",
        "NaN, 0, 2, ck_quartiers_latitude",
        "0, 180.5, 2, ck_quartiers_longitude",
        "0, -Infinity, 2, ck_quartiers_longitude",
        "0, 0, -0.1, ck_quartiers_rayon",
        "0, 0, NaN, ck_quartiers_rayon",
        "0, 0, Infinity, ck_quartiers_rayon",
    })
    @DisplayName("après V27, référentiel sain : contraintes des quartiers validées, toute écriture invalide refusée")
    void quartiersSains(String latitude, String longitude, String rayon, String contrainte) {
        migrerJusquAvantV27();
        quartier(5.32, -4.02, 2.0);
        quartier(90, 180, 0);

        migrerJusquA("27");

        assertThat(contraintesValidees()).isEqualTo(Map.of(
            "ck_quartiers_latitude", true, "ck_quartiers_longitude", true, "ck_quartiers_rayon", true));
        assertThatThrownBy(() -> jdbc.update("INSERT INTO quartiers (nom, ville, latitude, longitude, rayon_km) "
                + "VALUES ('Q', 'V', CAST(? AS DOUBLE PRECISION), CAST(? AS DOUBLE PRECISION), CAST(? AS DOUBLE PRECISION))",
            latitude, longitude, rayon))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining(contrainte);
    }

    @Test
    @DisplayName("quartier déjà invalide : la migration passe, la ligne est intacte, les contraintes restent à valider mais protègent toute écriture nouvelle")
    void quartierDejaInvalide() {
        migrerJusquAvantV27();
        UUID invalide = quartier(95, -4.02, 2.0);

        assertThatCode(() -> migrerJusquA("27")).doesNotThrowAnyException();

        assertThat(jdbc.queryForObject("SELECT latitude FROM quartiers WHERE id = ?", Double.class, invalide)).isEqualTo(95.0);
        assertThat(contraintesValidees()).isEqualTo(Map.of(
            "ck_quartiers_latitude", false, "ck_quartiers_longitude", false, "ck_quartiers_rayon", false));
        assertThatThrownBy(() -> quartier(-91, 0, 2.0)).hasMessageContaining("ck_quartiers_latitude");
        assertThatThrownBy(() -> jdbc.update("UPDATE quartiers SET rayon_km = -1 WHERE id = ?", invalide))
            .as("une mise à jour d'une ligne existante est contrôlée aussi").hasMessageContaining("ck_quartiers_");
    }

    private void migrerJusquA(String version) {
        Flyway.configure().dataSource(source).locations("classpath:db/migration").target(version).load().migrate();
    }

    /**
     * Jusqu'à la dernière migration avant V27, lue dans le dépôt : V24 sans #95 ni #102, V26 avec elles. Une version
     * écrite en dur échouerait (« failOnMissingTarget » de Flyway) tant que l'une d'elles n'est pas fusionnée.
     */
    private void migrerJusquAvantV27() {
        MigrationVersion v27 = MigrationVersion.fromVersion("27");
        MigrationVersion precedente = Arrays.stream(
                Flyway.configure().dataSource(source).locations("classpath:db/migration").load().info().all())
            .map(MigrationInfo::getVersion)
            .filter(version -> version.compareTo(v27) < 0)
            .max(Comparator.naturalOrder())
            .orElseThrow();
        migrerJusquA(precedente.getVersion());
    }

    private Map<String, Boolean> contraintesValidees() {
        Map<String, Boolean> validees = new HashMap<>();
        jdbc.query("SELECT conname, convalidated FROM pg_constraint WHERE conname LIKE 'ck\\_quartiers\\_%'", ligne -> {
            validees.put(ligne.getString("conname"), ligne.getBoolean("convalidated"));
        });
        return validees;
    }

    private Double[] position(UUID demande) {
        Map<String, Object> ligne = jdbc.queryForMap("SELECT latitude, longitude FROM demandes WHERE id = ?", demande);
        return new Double[] {(Double) ligne.get("latitude"), (Double) ligne.get("longitude")};
    }

    private UUID quartier(double latitude, double longitude, double rayonKm) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude, rayon_km) VALUES (?, ?, 'Test', ?, ?, ?)",
            id, "Quartier " + id, latitude, longitude, rayonKm);
        return id;
    }

    private UUID utilisateur(String role, UUID quartier) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role, quartier_id) VALUES (?, ?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role, quartier);
        return id;
    }

    private UUID prestataire(UUID quartier) {
        return utilisateur("PRESTATAIRE", quartier);
    }

    /** Tarif écrit tel quel par PostgreSQL (texte converti par la colonne) : {@code null} pour un service sans tarif. */
    private UUID service(UUID prestataire, String tarif) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO services_offerts (id, prestataire_id, categorie, titre, tarif) "
            + "VALUES (?, ?, 'PLOMBERIE', 'Service', CAST(CAST(? AS TEXT) AS NUMERIC))", id, prestataire, tarif);
        return id;
    }

    /** Coordonnées écrites telles quelles (« NaN », « Infinity » compris) ; {@code null} : absente. */
    private UUID demande(UUID client, String latitude, String longitude) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, categorie, titre, latitude, longitude, created_at, updated_at) "
                + "VALUES (?, ?, 'PLOMBERIE', 'Fuite', CAST(CAST(? AS TEXT) AS DOUBLE PRECISION), "
                + "CAST(CAST(? AS TEXT) AS DOUBLE PRECISION), ?, ?)",
            id, client, latitude, longitude, Timestamp.valueOf(U), Timestamp.valueOf(U));
        return id;
    }
}
