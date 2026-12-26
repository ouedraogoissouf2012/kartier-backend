package com.kartier.domain.exception;

/**
 * Aucun séquestre sur cette demande (#5), traduit en 404 : aucun devis n'y a été accepté. Renvoyé seulement à un
 * participant de la demande ; un tiers reçoit {@link AccesSequestreRefuseException#demandeInaccessible()}.
 */
public class SequestreIntrouvableException extends RessourceIntrouvableException {
    public SequestreIntrouvableException() {
        super(CodeRefus.SEQUESTRE_INTROUVABLE, "Aucun séquestre sur cette demande : aucun devis n'y a été accepté");
    }
}
