package com.kartier.domain.vo;

import com.kartier.domain.exception.CoordonneesInvalidesException;

import java.util.Optional;

/**
 * Point de la Terre en coordonnées GPS (WGS 84, degrés décimaux). Une instance désigne toujours un point réel :
 * latitude dans [-90, 90], longitude dans [-180, 180], valeurs finies (#11). Les bornes sont incluses. Sinon, la
 * construction lève {@link CoordonneesInvalidesException}, latitude contrôlée en premier. Le globe entier est accepté,
 * pas seulement la Côte d'Ivoire (#33, ADR 0014).
 */
public record GeoLocation(double latitude, double longitude) {

    public static final double LATITUDE_MAX = 90.0;
    public static final double LONGITUDE_MAX = 180.0;

    private static final double EARTH_RADIUS_KM = 6371.0;

    public GeoLocation {
        // !(x <= max) plutôt que x > max : NaN échoue à toute comparaison et doit être refusé.
        if (!(Math.abs(latitude) <= LATITUDE_MAX)) {
            throw new CoordonneesInvalidesException("Latitude invalide : un nombre compris entre -90 et 90 est attendu");
        }
        if (!(Math.abs(longitude) <= LONGITUDE_MAX)) {
            throw new CoordonneesInvalidesException("Longitude invalide : un nombre compris entre -180 et 180 est attendu");
        }
    }

    /**
     * Position facultative d'une saisie (#33) : les deux coordonnées d'un point de la Terre, ou aucune. Une coordonnée
     * seule ne désigne aucun point : elle est refusée, jamais complétée ni ignorée.
     *
     * @return vide si les deux coordonnées sont absentes
     * @throws CoordonneesInvalidesException si une seule est présente, ou si le point n'existe pas
     */
    public static Optional<GeoLocation> facultative(Double latitude, Double longitude) {
        if (latitude == null && longitude == null) {
            return Optional.empty();
        }
        if (latitude == null || longitude == null) {
            throw new CoordonneesInvalidesException("Coordonnées incomplètes : la latitude et la longitude vont ensemble");
        }
        return Optional.of(new GeoLocation(latitude, longitude));
    }

    /**
     * Distance du grand cercle (haversine, sphère de 6 371 km). Jamais NaN : aux antipodes, l'arrondi porte {@code a} à
     * 1 + 2,2e-16 (mesuré entre 5,32° N 4,02° O et son antipode, #33), et {@code sqrt(1 - a)} serait NaN ; {@code a} est
     * donc borné à 1. Il n'est jamais négatif : avec des latitudes de [-90, 90], ses deux termes sont positifs ou nuls.
     */
    public double distanceKmTo(GeoLocation other) {
        double dLat = Math.toRadians(other.latitude - this.latitude);
        double dLon = Math.toRadians(other.longitude - this.longitude);
        double a = Math.min(1.0, Math.sin(dLat / 2) * Math.sin(dLat / 2)
            + Math.cos(Math.toRadians(this.latitude))
            * Math.cos(Math.toRadians(other.latitude))
            * Math.sin(dLon / 2) * Math.sin(dLon / 2));
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }
}
