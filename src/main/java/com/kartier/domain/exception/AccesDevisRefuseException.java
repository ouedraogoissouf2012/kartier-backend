package com.kartier.domain.exception;

/**
 * Refus d'accès sur un devis ou sur les devis d'une demande (#49), traduit en 403 comme tout
 * {@link AccesRefuseException}. Une ressource inexistante et une ressource étrangère donnent exactement le même
 * refus : un tiers ne doit pas pouvoir deviner quels identifiants existent (même principe que #22).
 */
public final class AccesDevisRefuseException extends AccesRefuseException {

    private AccesDevisRefuseException(String message) {
        super(message);
    }

    /** Demande inexistante, ou à laquelle l'utilisateur ne participe pas. */
    public static AccesDevisRefuseException demandeInaccessible() {
        return new AccesDevisRefuseException("Demande inaccessible");
    }

    /** Devis inexistant, ou d'une demande à laquelle l'utilisateur ne participe pas. */
    public static AccesDevisRefuseException devisInaccessible() {
        return new AccesDevisRefuseException("Devis inaccessible");
    }

    /** Le participant n'est pas le prestataire de la demande. */
    public static AccesDevisRefuseException reserveAuPrestataire() {
        return new AccesDevisRefuseException("Seul le prestataire de la demande peut proposer un devis");
    }

    /** Le participant n'est pas le client de la demande. */
    public static AccesDevisRefuseException reserveAuClient() {
        return new AccesDevisRefuseException("Seul le client de la demande peut accepter ou refuser un devis");
    }
}
