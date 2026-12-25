package com.kartier.domain.exception;

/**
 * Refus d'accès sur le séquestre d'une demande (#5), traduit en 403 comme tout {@link AccesRefuseException}. Une
 * demande inexistante et une demande d'autrui donnent le même refus : un tiers ne doit pas pouvoir deviner quels
 * identifiants existent, ni si des fonds y sont séquestrés (même principe que #22, #49 et #9).
 */
public final class AccesSequestreRefuseException extends AccesRefuseException {

    private AccesSequestreRefuseException(String message) {
        super(message);
    }

    /** Demande inexistante, ou à laquelle l'utilisateur ne participe pas. */
    public static AccesSequestreRefuseException demandeInaccessible() {
        return new AccesSequestreRefuseException("Demande inaccessible");
    }

    /** Le participant n'est pas le client de la demande : seul le payeur libère ses fonds. */
    public static AccesSequestreRefuseException reserveAuClient() {
        return new AccesSequestreRefuseException("Seul le client de la demande peut libérer les fonds");
    }
}
