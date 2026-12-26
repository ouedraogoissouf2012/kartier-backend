package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.matching.RayonRecherche;
import com.kartier.domain.vo.GeoLocation;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Formule de la haversine sur PostgreSQL réel, aux points où l'arrondi menace (#33) : même point, antipodes, pôles,
 * antiméridien, coordonnées identiques répétées. Deux écritures de la même formule sont en jeu : {@code distance_km}
 * (V22, heatmap et surge) et l'expression de la recherche ({@code ServiceOffertJpaRepository}), jouée ici par
 * {@link ServicePersistenceAdapter}. La recherche calcule la distance de <b>tous</b> les quartiers de la table avant de
 * filtrer : une seule ligne qui ferait échouer le calcul ferait échouer toute recherche.
 *
 * <p>Mesuré sur la même image (PostgreSQL 15, 702 039 points, {@code tmp-back/issue-33/haversine}) : l'ancienne loi des
 * cosinus ({@code acos}, avant #66) recevait un argument de 1 + 2,2e-16 en 27 456 points (« input is out of range ») ;
 * aux antipodes, l'argument de la haversine dépasse 1 d'autant en 27 456 points, mais sa racine carrée retombe à 1 ;
 * {@code LEAST(1, …)} reste une défense. Sur 30 millions de paires de coordonnées valides, l'argument n'est jamais négatif.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ServicePersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class HaversinePointsExtremesIT extends AvecPostgresReel {

    /** Demi-tour du globe : π × 6 371 km. */
    private static final double DEMI_TOUR_KM = Math.PI * 6371;

    /** Grille de la Terre entière, pôles et antiméridien compris : latitude par 0,05°, longitude par 22,5°. */
    private static final String GRILLE = """
        SELECT la::float8 / 20 AS lat, lo::float8 / 2 AS lon
          FROM generate_series(-1800, 1800) la, generate_series(-360, 360, 45) lo
        """;

    @Autowired
    private ServicePersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("distance_km d'un point à lui-même : 0 exactement, sur toute la grille (pôles et antiméridien compris)")
    void memePoint() {
        Map<String, Object> bilan = jdbc.queryForMap("SELECT count(*) AS points, count(*) FILTER (WHERE d <> 0) AS non_nuls "
            + "FROM (SELECT distance_km(lat, lon, lat, lon) AS d FROM (" + GRILLE + ") g) t");

        assertThat((Long) bilan.get("points")).isEqualTo(3601L * 17);
        assertThat(bilan.get("non_nuls")).isEqualTo(0L);
    }

    @Test
    @DisplayName("distance_km aux antipodes : un demi-tour (π × 6 371 km) à 1 m près, jamais NaN ni d'erreur, sur toute la grille")
    void antipodes() {
        Map<String, Object> bilan = jdbc.queryForMap("""
            SELECT count(*) AS paires, min(d) AS minimum, max(d) AS maximum, count(*) FILTER (WHERE d = 'NaN') AS nan
              FROM (SELECT distance_km(lat, lon, -lat, CASE WHEN lon > 0 THEN lon - 180 ELSE lon + 180 END) AS d
                      FROM (%s) g) t
            """.formatted(GRILLE));

        assertThat((Long) bilan.get("paires")).isEqualTo(3601L * 17);
        assertThat(bilan.get("nan")).isEqualTo(0L);
        assertThat((Double) bilan.get("minimum")).isCloseTo(DEMI_TOUR_KM, within(0.001));
        assertThat((Double) bilan.get("maximum")).isCloseTo(DEMI_TOUR_KM, within(0.001));
    }

    @ParameterizedTest(name = "({0}, {1}) → ({2}, {3}) : {4} km")
    @CsvSource({
        // Le pôle est un seul point, quelle que soit la longitude.
        "90, 0, 90, 120, 0",
        "90, -180, 90, 180, 0",
        "-90, 45, -90, -135, 0",
        // Pôle à pôle, pôle à l'équateur.
        "90, 0, -90, 0, 20015.086796",
        "90, 0, 0, 0, 10007.543398",
        // L'antiméridien : 180 et -180 sont la même longitude ; 0,02° de part et d'autre à l'équateur.
        "0, 180, 0, -180, 0",
        "0, 179.99, 0, -179.99, 2.223898",
        // Abidjan et son antipode : l'argument de la haversine y vaut 1 + 2,2e-16 avant LEAST.
        "5.32, -4.02, -5.32, 175.98, 20015.086796",
    })
    @DisplayName("distance_km aux pôles, à l'antiméridien et aux antipodes : la valeur attendue, à 1 m près")
    void pointsParticuliers(double latitude1, double longitude1, double latitude2, double longitude2, double km) {
        Double distance = jdbc.queryForObject("SELECT distance_km(?, ?, ?, ?)", Double.class,
            latitude1, longitude1, latitude2, longitude2);

        assertThat(distance).isCloseTo(km, within(0.001));
    }

    @Test
    @DisplayName("recherche : cinq quartiers aux mêmes coordonnées que le point cherché, tous à 0 km exactement, départagés par identifiant")
    void coordonneesIdentiquesRepetees() {
        GeoLocation abidjan = new GeoLocation(5.32, -4.02);
        List<UUID> attendus = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            attendus.add(service(prestataire(quartier(abidjan.latitude(), abidjan.longitude()))));
        }
        attendus.sort(Comparator.comparing(UUID::toString));

        List<ServiceOffert> trouves = mesServices(adapter.findCandidats(abidjan, new RayonRecherche(0.001), null, 500), attendus);

        assertThat(trouves).extracting(ServiceOffert::getId).containsExactlyElementsOf(attendus);
        assertThat(trouves).allSatisfy(s -> assertThat(s.getDistanceKm()).isEqualTo(0.0));
        assertThat(mesServices(adapter.findCandidats(abidjan, new RayonRecherche(0.001), null, 500), attendus))
            .as("même recherche répétée : même résultat").extracting(ServiceOffert::getId).containsExactlyElementsOf(attendus);
    }

    @Test
    @DisplayName("recherche : un quartier à l'antipode du point cherché ne fait pas échouer la requête, il est simplement hors du rayon")
    void quartierAuxAntipodes() {
        UUID antipode = service(prestataire(quartier(-5.32, 175.98)));
        UUID voisin = service(prestataire(quartier(5.32, -4.02)));

        List<ServiceOffert> trouves = mesServices(
            adapter.findCandidats(new GeoLocation(5.32, -4.02), new RayonRecherche(RayonRecherche.MAX_KM), null, 500),
            List.of(antipode, voisin));

        assertThat(trouves).extracting(ServiceOffert::getId).containsExactly(voisin);
    }

    @Test
    @DisplayName("recherche au pôle Nord : les quartiers du pôle, quelle que soit leur longitude, sont à 0 km")
    void rechercheAuPole() {
        UUID longitude120 = service(prestataire(quartier(90, 120)));
        UUID longitudeMoins180 = service(prestataire(quartier(90, -180)));

        List<ServiceOffert> trouves = mesServices(
            adapter.findCandidats(new GeoLocation(90, -45), new RayonRecherche(1.0), null, 500),
            List.of(longitude120, longitudeMoins180));

        assertThat(trouves).extracting(ServiceOffert::getId).containsExactlyInAnyOrder(longitude120, longitudeMoins180);
        assertThat(trouves).allSatisfy(s -> assertThat(s.getDistanceKm()).isCloseTo(0.0, within(1e-9)));
    }

    @Test
    @DisplayName("recherche à cheval sur l'antiméridien : un quartier à 0,02° de l'autre côté est à 2,22 km, dans le rayon")
    void rechercheSurLAntimeridien() {
        UUID deLAutreCote = service(prestataire(quartier(0, -179.99)));

        List<ServiceOffert> trouves = mesServices(
            adapter.findCandidats(new GeoLocation(0, 179.99), new RayonRecherche(5.0), null, 500), List.of(deLAutreCote));

        assertThat(trouves).singleElement().satisfies(s -> assertThat(s.getDistanceKm()).isCloseTo(2.223898, within(1e-6)));
    }

    /** Les seuls services créés par le test, dans l'ordre de la recherche : la base des {@code *IT} est partagée. */
    private static List<ServiceOffert> mesServices(List<ServiceOffert> trouves, List<UUID> miens) {
        Set<UUID> ids = Set.copyOf(miens);
        return trouves.stream().filter(s -> ids.contains(s.getId())).toList();
    }

    private UUID quartier(double latitude, double longitude) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude) VALUES (?, ?, 'Test', ?, ?)",
            id, "Quartier " + id, latitude, longitude);
        return id;
    }

    private UUID prestataire(UUID quartier) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role, quartier_id) VALUES (?, ?, ?, '!aucune-connexion', 'PRESTATAIRE', ?)",
            id, "Prestataire " + id, id + "@example.test", quartier);
        return id;
    }

    private UUID service(UUID prestataire) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO services_offerts (id, prestataire_id, categorie, titre, disponible) VALUES (?, ?, 'PLOMBERIE', ?, TRUE)",
            id, prestataire, "Service " + id);
        return id;
    }
}
