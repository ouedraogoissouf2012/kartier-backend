package com.kartier.domain.exception;

/** Saisie d'une évaluation refusée par le domaine : note hors bornes, commentaire trop long (#7). Traduite en 400. */
public class EvaluationInvalideException extends SaisieInvalideException {
    public EvaluationInvalideException(String message) {
        super(CodeRefus.EVALUATION_INVALIDE, message);
    }
}
