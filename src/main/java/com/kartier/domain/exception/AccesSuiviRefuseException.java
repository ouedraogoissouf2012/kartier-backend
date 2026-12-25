package com.kartier.domain.exception;

/**
 * Refus d'accès au suivi GPS d'une demande (#11), traduit en 403 comme tout {@link AccesRefuseException}. Une demande
 * inexistante et une demande étrangère donnent exactement le même refus : un tiers ne doit pas pouvoir deviner quels
 * identifiants existent (même principe que #22 et #49).
 */
public final class AccesSuiviRefuseException extends AccesRefuseException {

    private AccesSuiviRefuseException(String message) {
        super(message);
    }

    /** Demande inexistante, ou à laquelle l'utilisateur ne participe pas. */
    public static AccesSuiviRefuseException demandeInaccessible() {
        return new AccesSuiviRefuseException("Demande inaccessible");
    }

    /** Le participant n'est pas le prestataire de la demande. */
    public static AccesSuiviRefuseException publicationReserveeAuPrestataire() {
        return new AccesSuiviRefuseException("Seul le prestataire de la demande publie sa position");
    }

    /** Le participant n'est pas le client de la demande. */
    public static AccesSuiviRefuseException suiviReserveAuClient() {
        return new AccesSuiviRefuseException("Seul le client de la demande suit la position du prestataire");
    }
}
