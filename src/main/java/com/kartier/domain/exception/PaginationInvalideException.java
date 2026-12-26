package com.kartier.domain.exception;

import com.kartier.domain.model.pagination.Pagination;

/**
 * Lecture d'une liste refusée (#32, ADR 0013) : taille de page hors bornes, curseur illisible ou forgé, ancien numéro de
 * page. Traduite en 400. Le message nomme le paramètre et les valeurs acceptées ; il ne renvoie jamais la valeur reçue.
 */
public class PaginationInvalideException extends SaisieInvalideException {

    private PaginationInvalideException(String message) {
        super(CodeRefus.PAGINATION_INVALIDE, message);
    }

    /** Taille de page hors de [1, {@link Pagination#TAILLE_MAX}]. */
    public static PaginationInvalideException taille() {
        return new PaginationInvalideException(
            "« taille » doit être un entier de 1 à " + Pagination.TAILLE_MAX + " (par défaut " + Pagination.TAILLE_PAR_DEFAUT + ")");
    }

    /** Curseur qui n'a pas été écrit par le serveur, ou abîmé en route. */
    public static PaginationInvalideException curseur() {
        return new PaginationInvalideException(
            "« curseur » illisible : reprendre la lecture sans curseur, ou avec celui rendu par la page précédente");
    }

    /** Ancien paramètre {@code page} de l'historique des messages : seule la première page (0) reste acceptée. */
    public static PaginationInvalideException pageObsolete() {
        return new PaginationInvalideException(
            "« page » n'est plus prise en charge au-delà de 0 : suivre le curseur rendu par la page précédente");
    }

    /** Ancien paramètre {@code size} et {@code taille} donnés ensemble avec deux valeurs différentes. */
    public static PaginationInvalideException taillesContradictoires() {
        return new PaginationInvalideException("« size » et « taille » donnent deux tailles différentes : n'utiliser que « taille »");
    }
}
