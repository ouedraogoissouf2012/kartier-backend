package com.kartier.domain.exception;

/**
 * Le compte de l'appelant est désactivé par un administrateur (#29, ADR 0010) : refus de la connexion (après vérification
 * du mot de passe, pour ne rien apprendre à qui ne le connaît pas) et de toute requête portant un jeton émis avant la
 * désactivation. 403, {@link CodeRefus#COMPTE_DESACTIVE} : le client déconnecte l'utilisateur (ADR 0009).
 */
public final class CompteDesactiveException extends AccesRefuseException {

    public CompteDesactiveException() {
        super(CodeRefus.COMPTE_DESACTIVE, "Compte désactivé");
    }
}
