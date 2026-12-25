package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.matching.RayonRecherche;
import com.kartier.domain.vo.GeoLocation;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Candidats d'une recherche (#13) sur PostgreSQL réel : géométrie (haversine), rayon bord compris, filtres, ordre,
 * plafond et lecture de chaque colonne. Chaque test place ses quartiers autour d'un centre tiré au hasard, loin de
 * toute autre donnée : la base partagée des {@code *IT} n'est jamais vidée.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ServicePersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ServicePersistenceAdapterIT extends AvecPostgresReel {

    /** Un kilomètre le long d'un méridien, en degrés de latitude (sphère de 6 371 km). */
    private static final double UN_KM = Math.toDegrees(1.0 / 6371.0);
    private static final LocalDateTime CREE_LE = LocalDateTime.of(2026, 12, 20, 14, 30, 15, 123_456_000);

    @Autowired
    private ServicePersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    private GeoLocation centre;

    @BeforeEach
    void centreIsole() {
        ThreadLocalRandom hasard = ThreadLocalRandom.current();
        centre = new GeoLocation(-60 + hasard.nextDouble() * 30, -170 + hasard.nextDouble() * 340);
    }

    @Test
    @DisplayName("au point même d'un quartier : distance 0 exactement, là où acos(cos…) dépassait 1 et faisait échouer la requête")
    void auPointMemeDUnQuartier() {
        // (5.32, -4.02) : l'argument d'acos de l'ancienne formule y vaut 1 + 2e-16, PostgreSQL refusait (« input is out of range »).
        GeoLocation abidjan = new GeoLocation(5.32, -4.02);
        UUID prestataire = prestataire(quartier(abidjan.latitude(), abidjan.longitude()), true, true, "PRESTATAIRE");
        UUID service = service(prestataire, "PLOMBERIE", true);

        List<ServiceOffert> trouves = adapter.findCandidats(abidjan, new RayonRecherche(0.001), null, 500);

        assertThat(trouves).filteredOn(s -> s.getId().equals(service)).singleElement()
            .satisfies(s -> assertThat(s.getDistanceKm()).isEqualTo(0.0));
    }

    @Test
    @DisplayName("dans le rayon seulement, du plus proche au plus éloigné ; même quartier : par identifiant ; distances de la haversine")
    void rayonEtOrdre() {
        UUID aUnKm = prestataire(quartierAuNord(1), true, true, "PRESTATAIRE");
        UUID aTroisKm = prestataire(quartierAuNord(3), true, true, "PRESTATAIRE");
        UUID aSixKm = prestataire(quartierAuNord(6), true, true, "PRESTATAIRE");
        UUID auCentre = prestataire(quartier(centre.latitude(), centre.longitude()), true, true, "PRESTATAIRE");
        UUID s3 = service(aTroisKm, "PLOMBERIE", true);
        // Cinq services dans le même quartier, donc à la même distance : sans départage par identifiant, l'ordre de
        // PostgreSQL ne retomberait sur le bon qu'une fois sur 120.
        List<UUID> memeQuartier = new ArrayList<>();
        for (String categorie : List.of("PLOMBERIE", "MENAGE", "JARDINAGE", "PEINTURE", "INFORMATIQUE")) {
            memeQuartier.add(service(aUnKm, categorie, true));
        }
        UUID s0 = service(auCentre, "JARDINAGE", true);
        service(aSixKm, "PLOMBERIE", true);
        memeQuartier.sort(Comparator.comparing(UUID::toString));
        List<UUID> attendus = new ArrayList<>(List.of(s0));
        attendus.addAll(memeQuartier);
        attendus.add(s3);

        List<ServiceOffert> trouves = adapter.findCandidats(centre, new RayonRecherche(5.0), null, 500);

        assertThat(trouves).extracting(ServiceOffert::getId).containsExactlyElementsOf(attendus);
        assertThat(trouves.get(0).getDistanceKm()).isEqualTo(0.0);
        assertThat(trouves.get(1).getDistanceKm()).isCloseTo(1.0, within(1e-9));
        assertThat(trouves.get(6).getDistanceKm()).isCloseTo(3.0, within(1e-9));
        for (ServiceOffert trouve : trouves) {
            GeoLocation quartier = new GeoLocation(trouve.getPrestataireLatitude(), trouve.getPrestataireLongitude());
            assertThat(trouve.getDistanceKm()).isCloseTo(centre.distanceKmTo(quartier), within(1e-9));
        }
    }

    @Test
    @DisplayName("rayon bord compris : un rayon égal à la distance d'un quartier le retient")
    void bordDuRayon() {
        UUID service = service(prestataire(quartierAuNord(2.5), true, true, "PRESTATAIRE"), "PLOMBERIE", true);
        double distance = adapter.findCandidats(centre, new RayonRecherche(10.0), null, 500).get(0).getDistanceKm();

        assertThat(adapter.findCandidats(centre, new RayonRecherche(distance), null, 500))
            .extracting(ServiceOffert::getId).containsExactly(service);
        assertThat(adapter.findCandidats(centre, new RayonRecherche(Math.nextDown(distance)), null, 500)).isEmpty();
    }

    @Test
    @DisplayName("seuls les services disponibles de prestataires actifs, au rôle PRESTATAIRE, situés, de la catégorie demandée")
    void filtres() {
        UUID quartier = quartierAuNord(1);
        UUID prestataire = prestataire(quartier, true, true, "PRESTATAIRE");
        UUID plomberie = service(prestataire, "PLOMBERIE", true);
        UUID menage = service(prestataire, "MENAGE", true);
        service(prestataire, "PLOMBERIE", false);
        service(prestataire(quartier, true, false, "PRESTATAIRE"), "PLOMBERIE", true);
        service(prestataire(quartier, true, true, "CLIENT"), "PLOMBERIE", true);
        service(prestataire(null, true, true, "PRESTATAIRE"), "PLOMBERIE", true);

        assertThat(adapter.findCandidats(centre, new RayonRecherche(5.0), CategorieService.PLOMBERIE, 500))
            .extracting(ServiceOffert::getId).containsExactly(plomberie);
        assertThat(adapter.findCandidats(centre, new RayonRecherche(5.0), null, 500))
            .extracting(ServiceOffert::getId).containsExactlyInAnyOrder(plomberie, menage);
    }

    @Test
    @DisplayName("plafond : les plus proches seulement, jamais plus que la limite")
    void plafond() {
        List<UUID> parDistance = new ArrayList<>();
        for (int km = 1; km <= 7; km++) {
            parDistance.add(service(prestataire(quartierAuNord(km * 0.5), true, true, "PRESTATAIRE"), "PLOMBERIE", true));
        }

        assertThat(adapter.findCandidats(centre, new RayonRecherche(5.0), null, 5))
            .extracting(ServiceOffert::getId).containsExactlyElementsOf(parDistance.subList(0, 5));
        assertThat(adapter.findCandidats(centre, new RayonRecherche(5.0), null, 7))
            .extracting(ServiceOffert::getId).containsExactlyElementsOf(parDistance);
    }

    @Test
    @DisplayName("chaque colonne relue à sa place : service, prestataire, quartier, vérification, date à la microseconde")
    void chaqueChamp() {
        UUID quartier = quartierAuNord(1);
        UUID prestataire = prestataire(quartier, true, true, "PRESTATAIRE");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO services_offerts (id, prestataire_id, categorie, titre, description, tarif, disponible, created_at) "
            + "VALUES (?, ?, 'ELECTRICITE', 'Pose de prises', 'Matériel fourni', 12500.50, TRUE, ?)", id, prestataire, CREE_LE);

        ServiceOffert trouve = adapter.findCandidats(centre, new RayonRecherche(5.0), null, 500).get(0);

        assertThat(trouve.getId()).isEqualTo(id);
        assertThat(trouve.getPrestataireId()).isEqualTo(prestataire);
        assertThat(trouve.getCategorie()).isEqualTo(CategorieService.ELECTRICITE);
        assertThat(trouve.getTitre()).isEqualTo("Pose de prises");
        assertThat(trouve.getDescription()).isEqualTo("Matériel fourni");
        assertThat(trouve.getTarif()).isEqualByComparingTo(new BigDecimal("12500.50"));
        assertThat(trouve.isDisponible()).isTrue();
        assertThat(trouve.getCreatedAt()).isEqualTo(CREE_LE);
        assertThat(trouve.getPrestataireNom()).isEqualTo("Prestataire " + prestataire);
        assertThat(trouve.getPrestatairePhotoUrl()).isEqualTo("https://cdn.example.test/" + prestataire + ".jpg");
        assertThat(trouve.getPrestataireLatitude()).isEqualTo(centre.latitude() + UN_KM);
        assertThat(trouve.getPrestataireLongitude()).isEqualTo(centre.longitude());
        assertThat(trouve.isPrestataireVerifie()).isTrue();
        assertThat(trouve.getDistanceKm()).isCloseTo(1.0, within(1e-9));

        jdbc.update("UPDATE users SET verifie = FALSE, photo_url = NULL WHERE id = ?", prestataire);
        jdbc.update("UPDATE services_offerts SET description = NULL, tarif = NULL WHERE id = ?", id);
        ServiceOffert relu = adapter.findCandidats(centre, new RayonRecherche(5.0), null, 500).get(0);
        assertThat(relu.isPrestataireVerifie()).isFalse();
        assertThat(relu.getPrestatairePhotoUrl()).isNull();
        assertThat(relu.getDescription()).isNull();
        assertThat(relu.getTarif()).isNull();
    }

    private UUID quartierAuNord(double km) {
        return quartier(centre.latitude() + km * UN_KM, centre.longitude());
    }

    private UUID quartier(double latitude, double longitude) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude) VALUES (?, ?, 'Test', ?, ?)",
            id, "Quartier " + id, latitude, longitude);
        return id;
    }

    private UUID prestataire(UUID quartier, boolean verifie, boolean actif, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role, photo_url, quartier_id, actif, verifie) "
                + "VALUES (?, ?, ?, '!aucune-connexion', ?, ?, ?, ?, ?)",
            id, "Prestataire " + id, id + "@example.test", role, "https://cdn.example.test/" + id + ".jpg", quartier, actif, verifie);
        return id;
    }

    private UUID service(UUID prestataire, String categorie, boolean disponible) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO services_offerts (id, prestataire_id, categorie, titre, disponible) VALUES (?, ?, ?, ?, ?)",
            id, prestataire, categorie, "Service " + id, disponible);
        return id;
    }
}
