package com.kartier.domain.vo;

import com.kartier.domain.exception.CoordonneesInvalidesException;

/**
 * Point de la Terre en coordonnées GPS (WGS 84, degrés décimaux). Une instance désigne toujours un point réel :
 * latitude dans [-90, 90], longitude dans [-180, 180], valeurs finies (#11). Les bornes sont incluses. Sinon, la
 * construction lève {@link CoordonneesInvalidesException}, latitude contrôlée en premier.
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

    public double distanceKmTo(GeoLocation other) {
        double dLat = Math.toRadians(other.latitude - this.latitude);
        double dLon = Math.toRadians(other.longitude - this.longitude);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
            + Math.cos(Math.toRadians(this.latitude))
            * Math.cos(Math.toRadians(other.latitude))
            * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }
}
