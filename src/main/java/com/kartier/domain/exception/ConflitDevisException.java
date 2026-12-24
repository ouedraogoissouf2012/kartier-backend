package com.kartier.domain.exception;

/**
 * L'état du devis ou de sa demande ne permet pas l'opération (#49), traduit en 409 : devis qui n'est plus en
 * attente, devis expiré, demande terminée ou annulée, devis déjà accepté, ou modification concurrente détectée
 * à l'enregistrement. Recharger l'état avant de recommencer.
 */
public class ConflitDevisException extends RuntimeException {
    public ConflitDevisException(String message) {
        super(message);
    }
}
