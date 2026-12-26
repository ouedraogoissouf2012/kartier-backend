package com.kartier.domain.exception;

/**
 * Saisie refusée par le domaine (#28) : valeur hors bornes, texte absent ou trop long, format non accepté… Toutes les
 * sous-classes sont traduites en 400 par la couche web, sauf celles qu'un gestionnaire plus précis traduit autrement
 * (taille au-delà du maximum : 413). Le message ne renvoie jamais une valeur reçue qui pourrait être sensible.
 */
public abstract class SaisieInvalideException extends RefusMetierException {

    protected SaisieInvalideException(CodeRefus code, String message) {
        super(code, message);
    }
}
