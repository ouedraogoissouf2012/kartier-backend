package com.kartier.domain.exception;

/**
 * Plage de cohortes refusée (#17) : mois mal écrit, plage à l'envers, trop longue, avant 2000 ou après le mois en cours.
 * Traduite en 400. Le message ne renvoie jamais la valeur reçue.
 */
public class PlageCohortesInvalideException extends SaisieInvalideException {
    public PlageCohortesInvalideException(String message) {
        super(CodeRefus.PLAGE_COHORTES_INVALIDE, message);
    }
}
