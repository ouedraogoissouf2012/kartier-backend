package com.kartier.domain.exception;

/**
 * Refus d'accès au KYC (#8), traduit en 403 comme tout {@link AccesRefuseException}. Un compte inconnu reçoit le
 * même refus qu'un compte du mauvais rôle : l'API ne confirme pas l'existence d'un compte.
 */
public final class AccesKycRefuseException extends AccesRefuseException {

    private AccesKycRefuseException(String message) {
        super(message);
    }

    private AccesKycRefuseException(CodeRefus code, String message) {
        super(code, message);
    }

    /** Soumission par un compte qui n'est pas prestataire (client, administrateur, compte inconnu). */
    public static AccesKycRefuseException reserveAuxPrestataires() {
        return new AccesKycRefuseException("Seul un prestataire peut soumettre une pièce d'identité");
    }

    /** Lecture du statut KYC par un compte qui n'est pas prestataire. */
    public static AccesKycRefuseException dossierReserveAuxPrestataires() {
        return new AccesKycRefuseException("Seul un prestataire a un dossier de vérification d'identité");
    }

    /** Compte désactivé dont le jeton est encore valide (#29). */
    public static AccesKycRefuseException compteDesactive() {
        return new AccesKycRefuseException(CodeRefus.COMPTE_DESACTIVE, "Compte désactivé");
    }

    /** Décision, lecture d'une pièce ou de la file d'examen par un compte qui n'est pas un administrateur actif. */
    public static AccesKycRefuseException reserveAuxAdministrateurs() {
        return new AccesKycRefuseException("Réservé aux administrateurs");
    }
}
