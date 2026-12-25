package com.kartier.domain.exception;

/**
 * Lecture d'une statistique d'administration (heatmap des demandes #15, rétention des cohortes #17) par un compte qui
 * n'est pas un administrateur actif en base. Traduite en 403 comme tout {@link AccesRefuseException} : le rôle du jeton ne suffit pas (#29).
 */
public final class AccesAnalyticsRefuseException extends AccesRefuseException {

    private AccesAnalyticsRefuseException(String message) {
        super(message);
    }

    public static AccesAnalyticsRefuseException reserveAuxAdministrateurs() {
        return new AccesAnalyticsRefuseException("Réservé aux administrateurs");
    }
}
