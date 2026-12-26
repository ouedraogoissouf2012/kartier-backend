package com.kartier.domain.vo;

import com.kartier.domain.exception.CoordonneesInvalidesException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Coordonnées GPS (WGS 84) : une {@link GeoLocation} n'existe que si elle désigne un point de la Terre (#11). Une
 * position du prestataire hors bornes, ou non finie, est refusée avant d'être stockée ou diffusée.
 */
class GeoLocationTest {

    @ParameterizedTest(name = "({0}, {1})")
    @CsvSource({
        "5.3364, -4.0267",
        "90, 180",
        "-90, -180",
        "0, 0",
        "-0.0, -0.0",
    })
    @DisplayName("latitude dans [-90, 90] et longitude dans [-180, 180], bornes incluses : acceptées telles quelles")
    void coordonneesValides(double latitude, double longitude) {
        GeoLocation point = new GeoLocation(latitude, longitude);

        assertThat(point.latitude()).isEqualTo(latitude);
        assertThat(point.longitude()).isEqualTo(longitude);
    }

    @ParameterizedTest(name = "latitude {0}")
    @ValueSource(doubles = {90.000001, -90.000001, 91, -91, 180, Double.MAX_VALUE, -Double.MAX_VALUE,
        Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    @DisplayName("latitude hors de [-90, 90] ou non finie : refusée, avec un message qui ne renvoie pas la valeur")
    void latitudeInvalide(double latitude) {
        assertThatThrownBy(() -> new GeoLocation(latitude, 0))
            .isInstanceOf(CoordonneesInvalidesException.class)
            .hasMessage("Latitude invalide : un nombre compris entre -90 et 90 est attendu");
    }

    @ParameterizedTest(name = "longitude {0}")
    @ValueSource(doubles = {180.000001, -180.000001, 181, -181, 360, Double.MAX_VALUE, -Double.MAX_VALUE,
        Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    @DisplayName("longitude hors de [-180, 180] ou non finie : refusée")
    void longitudeInvalide(double longitude) {
        assertThatThrownBy(() -> new GeoLocation(0, longitude))
            .isInstanceOf(CoordonneesInvalidesException.class)
            .hasMessage("Longitude invalide : un nombre compris entre -180 et 180 est attendu");
    }

    @Test
    @DisplayName("la latitude est contrôlée avant la longitude")
    void latitudeDAbord() {
        assertThatThrownBy(() -> new GeoLocation(Double.NaN, Double.NaN))
            .hasMessageStartingWith("Latitude invalide");
    }

    @Test
    @DisplayName("distance inchangée par la validation : 0,04° de latitude et 0,02° de longitude près d'Abidjan, environ 4,97 km")
    void distance() {
        GeoLocation plateau = new GeoLocation(5.3200, -4.0200);
        GeoLocation cocody = new GeoLocation(5.3600, -4.0000);

        assertThat(plateau.distanceKmTo(cocody)).isCloseTo(4.97, within(0.05));
        assertThat(plateau.distanceKmTo(plateau)).isZero();
    }

    @ParameterizedTest(name = "({0}, {1}) → ({2}, {3}) : {4} km")
    @CsvSource({
        // Antipodes : la moitié d'un grand cercle, π × 6 371 km.
        "5.32, -4.02, -5.32, 175.98, 20015.086796",
        "0, 0, 0, 180, 20015.086796",
        "90, 0, -90, 0, 20015.086796",
        // Pôle et équateur : un quart de grand cercle.
        "90, 0, 0, 0, 10007.543398",
        // Le pôle est un seul point, quelle que soit sa longitude ; l'antiméridien aussi.
        "90, -180, 90, 75, 0",
        "-90, 10, -90, -170, 0",
        "0, 180, 0, -180, 0",
    })
    @DisplayName("points extrêmes (antipodes, pôles, antiméridien) : la distance reste un nombre, jamais NaN")
    void distancesExtremes(double latitude1, double longitude1, double latitude2, double longitude2, double km) {
        double distance = new GeoLocation(latitude1, longitude1).distanceKmTo(new GeoLocation(latitude2, longitude2));

        assertThat(distance).isCloseTo(km, within(1e-6));
    }

    @Test
    @DisplayName("position facultative : aucune coordonnée, aucune position")
    void positionAbsente() {
        assertThat(GeoLocation.facultative(null, null)).isEmpty();
    }

    @ParameterizedTest(name = "({0}, {1})")
    @CsvSource({"5.3364, -4.0267", "90, 180", "-90, -180", "0, 0"})
    @DisplayName("position facultative : les deux coordonnées d'un point de la Terre, acceptées telles quelles")
    void positionComplete(double latitude, double longitude) {
        assertThat(GeoLocation.facultative(latitude, longitude)).contains(new GeoLocation(latitude, longitude));
    }

    @Test
    @DisplayName("position facultative : une coordonnée seule ne désigne aucun point, refusée")
    void coordonneeSeule() {
        assertThatThrownBy(() -> GeoLocation.facultative(5.3364, null))
            .isInstanceOf(CoordonneesInvalidesException.class)
            .hasMessage("Coordonnées incomplètes : la latitude et la longitude vont ensemble");
        assertThatThrownBy(() -> GeoLocation.facultative(null, -4.0267))
            .isInstanceOf(CoordonneesInvalidesException.class)
            .hasMessage("Coordonnées incomplètes : la latitude et la longitude vont ensemble");
    }

    @Test
    @DisplayName("position facultative : les deux coordonnées, l'une hors bornes ou non finie, refusées comme un point")
    void positionHorsBornes() {
        assertThatThrownBy(() -> GeoLocation.facultative(90.000001, 0.0))
            .hasMessage("Latitude invalide : un nombre compris entre -90 et 90 est attendu");
        assertThatThrownBy(() -> GeoLocation.facultative(0.0, Double.POSITIVE_INFINITY))
            .hasMessage("Longitude invalide : un nombre compris entre -180 et 180 est attendu");
    }
}
