package com.kartier.domain.exception;

/**
 * L'état du dossier KYC ne permet pas l'opération (#8), traduit en 409 : soumission pendant l'examen ou après
 * validation, décision sur un dossier qui n'est plus en attente, ou modification concurrente détectée à
 * l'enregistrement. Recharger le dossier avant de recommencer.
 */
public class ConflitKycException extends RuntimeException {
    public ConflitKycException(String message) {
        super(message);
    }
}
