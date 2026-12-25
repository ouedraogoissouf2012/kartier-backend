package com.kartier.domain.exception;

import com.kartier.domain.model.litige.ActeurLitige;

/**
 * Refus d'accès sur un litige ou sur les litiges d'une demande (#9), traduit en 403 comme tout
 * {@link AccesRefuseException}. Une ressource inexistante et une ressource d'autrui donnent le même refus : un tiers ne
 * doit pas pouvoir deviner quels identifiants existent (même principe que #22 et #49).
 */
public final class AccesLitigeRefuseException extends AccesRefuseException {

    private AccesLitigeRefuseException(String message) {
        super(message);
    }

    /** Demande inexistante, ou à laquelle l'utilisateur ne participe pas. */
    public static AccesLitigeRefuseException demandeInaccessible() {
        return new AccesLitigeRefuseException("Demande inaccessible");
    }

    /** Litige inexistant, ou d'une demande à laquelle l'utilisateur ne participe pas. */
    public static AccesLitigeRefuseException litigeInaccessible() {
        return new AccesLitigeRefuseException("Litige inaccessible");
    }

    /** La transition existe, mais pas pour cet acteur (la partie mise en cause qui voudrait retirer le litige…). */
    public static AccesLitigeRefuseException actionReservee(ActeurLitige acteur, String action) {
        return new AccesLitigeRefuseException(switch (acteur) {
            case AUTEUR -> "L'auteur du litige ne peut pas " + action;
            case DEFENDEUR -> "Seul l'auteur du litige peut " + action;
            case ADMINISTRATEUR -> "Un administrateur ne peut pas " + action;
        });
    }

    /** Décision ou lecture d'administration par un compte qui n'est pas un administrateur actif. */
    public static AccesLitigeRefuseException reserveAuxAdministrateurs() {
        return new AccesLitigeRefuseException("Réservé aux administrateurs");
    }
}
