package com.kartier.domain.exception;

/**
 * Saisie refusée par le domaine (#9), traduite en 400 : motif absent ou étranger à la partie qui l'invoque,
 * description ou motivation absente, trop courte, trop longue ou avec un caractère de contrôle, décision incomplète
 * ou ambiguë.
 */
public class LitigeInvalideException extends SaisieInvalideException {
    public LitigeInvalideException(String message) {
        super(CodeRefus.LITIGE_INVALIDE, message);
    }
}
