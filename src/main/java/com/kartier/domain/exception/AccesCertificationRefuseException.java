package com.kartier.domain.exception;

/**
 * Refus d'accès au badge « Artisan Certifié Kartier » (#38), traduit en 403 comme tout
 * {@link AccesRefuseException}. Un compte inconnu reçoit le même refus qu'un compte du mauvais rôle : l'API ne
 * confirme pas l'existence d'un compte.
 */
public final class AccesCertificationRefuseException extends AccesRefuseException {

    private AccesCertificationRefuseException(String message) {
        super(message);
    }

    /** Lecture ou demande de badge par un compte qui n'est pas prestataire (client, administrateur, compte inconnu). */
    public static AccesCertificationRefuseException reserveAuxPrestataires() {
        return new AccesCertificationRefuseException("Seul un prestataire peut demander le badge « Artisan Certifié Kartier »");
    }

    /** Prise en revue, décision ou lecture de la file par un compte qui n'est pas un administrateur actif. */
    public static AccesCertificationRefuseException reserveAuxAdministrateurs() {
        return new AccesCertificationRefuseException("Réservé aux administrateurs");
    }
}
