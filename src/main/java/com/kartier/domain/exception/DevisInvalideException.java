package com.kartier.domain.exception;

/** Saisie d'un devis refusée par le domaine (#49) : montant hors bornes, description absente ou trop longue. Traduite en 400. */
public class DevisInvalideException extends SaisieInvalideException {
    public DevisInvalideException(String message) {
        super(CodeRefus.DEVIS_INVALIDE, message);
    }
}
