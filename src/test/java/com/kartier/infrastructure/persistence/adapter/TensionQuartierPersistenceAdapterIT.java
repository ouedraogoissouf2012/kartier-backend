package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.surge.TensionQuartier;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Requête de l'offre et de la demande d'un quartier (surge pricing, #14) sur PostgreSQL réel : mêmes règles que le faux
 * en mémoire de {@code ComputeSurgePricingServiceTest} ({@code InMemoryTensionQuartier}).
 *
 * <ul>
 *   <li>demande comptée : OUVERTE, créée dans [début, fin] (bornes incluses, à la microseconde), coordonnées
 *       renseignées, rattachée au quartier ;</li>
 *   <li>rattachement : parmi les quartiers dont la zone (centre, {@code rayon_km}, bord inclus) contient la demande,
 *       le plus proche ; à égalité de distance, le plus petit identifiant ;</li>
 *   <li>prestataire compté : rôle PRESTATAIRE, actif, {@code quartier_id} du quartier, au moins un service disponible.</li>
 * </ul>
 *
 * <p>La base est partagée par tous les {@code *IT} et rien n'y est effacé : chaque test pose ses quartiers dans une
 * zone vierge (latitude 40° N, 2° de longitude d'écart d'un test à l'autre, soit environ 170 km), loin de toute autre
 * donnée ; les demandes des autres tests n'ont pas de coordonnées ou sont ailleurs.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TensionQuartierPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TensionQuartierPersistenceAdapterIT extends AvecPostgresReel {

    private static final AtomicInteger ZONES = new AtomicInteger();
    private static final double KM_PAR_DEGRE = 111.195;
    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 25, 10, 0);
    private static final LocalDateTime DEBUT = FIN.minusHours(24);
    private static final LocalDateTime DEDANS = FIN.minusHours(1);

    @Autowired
    private TensionQuartierPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    private double latitudeBase;
    private double longitudeBase;
    private UUID client;

    @BeforeEach
    void zoneVierge() {
        latitudeBase = 40.0;
        longitudeBase = -170.0 + 2.0 * ZONES.getAndIncrement();
        client = utilisateur("CLIENT", null, true);
    }

    @Test
    @DisplayName("quartier inconnu : rien")
    void quartierInconnu() {
        assertThat(adapter.loadPour(UUID.randomUUID(), DEBUT, FIN)).isEmpty();
    }

    @Test
    @DisplayName("quartier sans demande ni prestataire : son nom, sa ville, 0 et 0")
    void quartierVide() {
        UUID quartier = quartier("Angré", 0, 0, 2.0);

        assertThat(adapter.loadPour(quartier, DEBUT, FIN))
            .contains(new TensionQuartier(quartier, "Angré", "Ville de test", 0, 0));
    }

    @Test
    @DisplayName("seules les demandes OUVERTE comptent : EN_COURS, TERMINEE et ANNULEE sont ignorées")
    void seulesLesDemandesOuvertes() {
        UUID quartier = quartier("Angré", 0, 0, 2.0);
        demande(0, 0, "OUVERTE", DEDANS);
        demande(0.3, 0, "OUVERTE", DEDANS);
        demande(0, 0, "EN_COURS", DEDANS);
        demande(0, 0, "TERMINEE", DEDANS);
        demande(0, 0, "ANNULEE", DEDANS);

        assertThat(demandesDe(quartier)).isEqualTo(2);
    }

    @Test
    @DisplayName("fenêtre [début, fin] bornes incluses, à la microseconde près")
    void bornesDeLaFenetre() {
        UUID quartier = quartier("Angré", 0, 0, 2.0);
        demande(0, 0, "OUVERTE", DEBUT);
        demande(0, 0, "OUVERTE", FIN);
        demande(0, 0, "OUVERTE", DEBUT.minusNanos(1_000));
        demande(0, 0, "OUVERTE", FIN.plusNanos(1_000));
        demande(0, 0, "OUVERTE", DEBUT.minusDays(30));

        assertThat(demandesDe(quartier)).isEqualTo(2);
        assertThat(adapter.loadPour(quartier, DEBUT.minusNanos(1_000), FIN.plusNanos(1_000)).orElseThrow()
            .demandesOuvertes()).isEqualTo(4);
    }

    @Test
    @DisplayName("demande sans latitude ou sans longitude : rattachée à aucun quartier")
    void sansCoordonnees() {
        UUID quartier = quartier("Angré", 0, 0, 2.0);
        demande(0, 0, "OUVERTE", DEDANS);
        demandeSansCoordonnees(true, false);
        demandeSansCoordonnees(false, true);
        demandeSansCoordonnees(false, false);

        assertThat(demandesDe(quartier)).isEqualTo(1);
    }

    @Test
    @DisplayName("rayon du quartier : 0,9 km d'un quartier de 1 km comptée, 1,1 km non ; chaque quartier a son rayon")
    void rayonDuQuartier() {
        UUID petit = quartier("Petit", 0, 0, 1.0);
        UUID grand = quartier("Grand", 0, 20, 3.0);
        demande(0.9, 0, "OUVERTE", DEDANS);
        demande(0, -0.9, "OUVERTE", DEDANS);
        demande(1.1, 0, "OUVERTE", DEDANS);
        demande(0, 22.9, "OUVERTE", DEDANS);
        demande(0, 23.1, "OUVERTE", DEDANS);

        assertThat(demandesDe(petit)).isEqualTo(2);
        assertThat(demandesDe(grand)).isEqualTo(1);
    }

    @Test
    @DisplayName("dans deux zones : la demande va au quartier dont le centre est le plus proche, jamais aux deux")
    void plusProche() {
        UUID ouest = quartier("Ouest", 0, 0, 2.0);
        UUID est = quartier("Est", 0, 3, 2.0);
        demande(0, 1.4, "OUVERTE", DEDANS);
        demande(0, 1.6, "OUVERTE", DEDANS);
        demande(0, 1.6, "OUVERTE", DEDANS);

        assertThat(demandesDe(ouest)).isEqualTo(1);
        assertThat(demandesDe(est)).isEqualTo(2);
    }

    @Test
    @DisplayName("un centre plus proche dont la zone ne contient pas la demande ne la prend pas : elle reste au quartier qui la contient")
    void seulementLesZonesQuiContiennent() {
        UUID large = quartier("Large", 0, 0, 2.5);
        UUID etroit = quartier("Étroit", 0, 2, 0.5);
        demande(0, 1.2, "OUVERTE", DEDANS);

        assertThat(demandesDe(large)).isEqualTo(1);
        assertThat(demandesDe(etroit)).isZero();
    }

    @Test
    @DisplayName("hors de toute zone : rattachée à aucun quartier, même au plus proche")
    void horsDeToutesLesZones() {
        UUID quartier = quartier("Angré", 0, 0, 2.0);
        demande(0, 5, "OUVERTE", DEDANS);

        assertThat(demandesDe(quartier)).isZero();
    }

    @Test
    @DisplayName("à égale distance (quartiers de même centre) : au plus petit identifiant, dans l'ordre des UUID de PostgreSQL")
    void egaliteDeDistance() {
        String suite = UUID.randomUUID().toString().substring(1);
        // « 0… » précède « f… » pour PostgreSQL (octets non signés) ; UUID.compareTo, qui compare des long signés, dirait l'inverse.
        UUID petit = UUID.fromString("0" + suite);
        UUID grand = UUID.fromString("f" + suite);
        quartier(grand, "Doublon B", 0, 0, 2.0);
        quartier(petit, "Doublon A", 0, 0, 2.0);
        demande(0, 0, "OUVERTE", DEDANS);
        demande(0, 0.5, "OUVERTE", DEDANS);

        assertThat(demandesDe(petit)).isEqualTo(2);
        assertThat(demandesDe(grand)).isZero();
    }

    @Test
    @DisplayName("prestataires : actifs, du quartier, avec au moins un service disponible, comptés une fois chacun")
    void prestataires() {
        UUID quartier = quartier("Angré", 0, 0, 2.0);
        UUID autreQuartier = quartier("Riviera", 0, 30, 2.0);
        services(utilisateur("PRESTATAIRE", quartier, true), true, true);
        services(utilisateur("PRESTATAIRE", quartier, true), false, true);
        services(utilisateur("PRESTATAIRE", quartier, false), true);
        services(utilisateur("PRESTATAIRE", quartier, true), false, false);
        utilisateur("PRESTATAIRE", quartier, true);
        services(utilisateur("CLIENT", quartier, true), true);
        services(utilisateur("ADMIN", quartier, true), true);
        services(utilisateur("PRESTATAIRE", autreQuartier, true), true);
        services(utilisateur("PRESTATAIRE", null, true), true);

        TensionQuartier tension = adapter.loadPour(quartier, DEBUT, FIN).orElseThrow();

        assertThat(tension.prestatairesDisponibles()).isEqualTo(2);
        assertThat(adapter.loadPour(autreQuartier, DEBUT, FIN).orElseThrow().prestatairesDisponibles()).isEqualTo(1);
    }

    @Test
    @DisplayName("demandes et prestataires du même quartier ensemble : 7 demandes ouvertes pour 2 prestataires")
    void ensemble() {
        UUID quartier = quartier("Angré", 0, 0, 2.0);
        for (int i = 0; i < 7; i++) {
            demande(0.1 * i, 0, "OUVERTE", DEDANS);
        }
        services(utilisateur("PRESTATAIRE", quartier, true), true);
        services(utilisateur("PRESTATAIRE", quartier, true), true);

        assertThat(adapter.loadPour(quartier, DEBUT, FIN))
            .contains(new TensionQuartier(quartier, "Angré", "Ville de test", 7, 2));
    }

    private long demandesDe(UUID quartier) {
        return adapter.loadPour(quartier, DEBUT, FIN).orElseThrow().demandesOuvertes();
    }

    /** Quartier centré à {@code kmNord}, {@code kmEst} de la base de ce test. */
    private UUID quartier(String nom, double kmNord, double kmEst, double rayonKm) {
        UUID id = UUID.randomUUID();
        quartier(id, nom, kmNord, kmEst, rayonKm);
        return id;
    }

    private void quartier(UUID id, String nom, double kmNord, double kmEst, double rayonKm) {
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude, rayon_km) VALUES (?, ?, ?, ?, ?, ?)",
            id, nom, "Ville de test", latitude(kmNord), longitude(kmEst), rayonKm);
    }

    private void demande(double kmNord, double kmEst, String statut, LocalDateTime creeeLe) {
        jdbc.update("""
            INSERT INTO demandes (id, client_id, categorie, titre, latitude, longitude, statut, created_at, updated_at)
            VALUES (?, ?, 'PLOMBERIE', 'Fuite sous l''évier', ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), client, latitude(kmNord), longitude(kmEst), statut, ts(creeeLe), ts(creeeLe));
    }

    private void demandeSansCoordonnees(boolean avecLatitude, boolean avecLongitude) {
        jdbc.update("""
            INSERT INTO demandes (id, client_id, categorie, titre, latitude, longitude, statut, created_at, updated_at)
            VALUES (?, ?, 'PLOMBERIE', 'Fuite sous l''évier', ?, ?, 'OUVERTE', ?, ?)
            """, UUID.randomUUID(), client, avecLatitude ? latitude(0) : null, avecLongitude ? longitude(0) : null,
            ts(DEDANS), ts(DEDANS));
    }

    private UUID utilisateur(String role, UUID quartier, boolean actif) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role, quartier_id, actif) VALUES (?, ?, ?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role, quartier, actif);
        return id;
    }

    private void services(UUID prestataire, boolean... disponibles) {
        for (boolean disponible : disponibles) {
            jdbc.update("INSERT INTO services_offerts (prestataire_id, categorie, titre, disponible) VALUES (?, 'PLOMBERIE', ?, ?)",
                prestataire, "Plomberie générale", disponible);
        }
    }

    private double latitude(double kmNord) {
        return latitudeBase + kmNord / KM_PAR_DEGRE;
    }

    private double longitude(double kmEst) {
        return longitudeBase + kmEst / (KM_PAR_DEGRE * Math.cos(Math.toRadians(latitudeBase)));
    }

    private static Timestamp ts(LocalDateTime t) {
        return Timestamp.valueOf(t);
    }
}
