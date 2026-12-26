package com.kartier.domain.exception;

/**
 * Aucun utilisateur ne porte cet identifiant (#28) : 404, {@link CodeRefus#UTILISATEUR_INTROUVABLE}. Réservé aux lectures
 * et écritures où l'existence d'un compte n'est pas un secret pour l'appelant : administration des comptes, compte de
 * l'appelant lui-même, profil public (#81). Là où un tiers ne doit pas apprendre qu'un compte existe, l'API répond par
 * un refus d'accès uniforme (ADR 0007).
 */
public class UtilisateurIntrouvableException extends RessourceIntrouvableException {

    public UtilisateurIntrouvableException() {
        super(CodeRefus.UTILISATEUR_INTROUVABLE, "Utilisateur introuvable");
    }
}
