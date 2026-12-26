package com.kartier.domain.exception;

/**
 * Refus de publier un service (#24), traduit en 403 comme tout {@link AccesRefuseException}. Le rôle et l'état du compte
 * sont lus en base : le rôle du jeton ne suffit pas.
 */
public final class AccesServiceRefuseException extends AccesRefuseException {

    private AccesServiceRefuseException(String message) {
        super(message);
    }

    private AccesServiceRefuseException(CodeRefus code, String message) {
        super(code, message);
    }

    /** Publication par un compte qui n'est pas prestataire en base (client, administrateur, compte inconnu). */
    public static AccesServiceRefuseException reserveAuxPrestataires() {
        return new AccesServiceRefuseException("Seul un prestataire peut publier un service");
    }

    /** Prestataire désactivé dont le jeton est encore valide (#29). */
    public static AccesServiceRefuseException compteDesactive() {
        return new AccesServiceRefuseException(CodeRefus.COMPTE_DESACTIVE, "Compte désactivé");
    }
}
