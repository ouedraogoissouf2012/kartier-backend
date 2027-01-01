package com.kartier.domain.exception;

/**
 * Tarif d'un service refusé par le domaine (#33) : nul, négatif, décimal ou au-delà du maximum. Traduit en 400. Le message
 * ne renvoie jamais la valeur reçue.
 */
public class TarifInvalideException extends SaisieInvalideException {
    public TarifInvalideException(String message) {
        super(CodeRefus.TARIF_INVALIDE, message);
    }
}
