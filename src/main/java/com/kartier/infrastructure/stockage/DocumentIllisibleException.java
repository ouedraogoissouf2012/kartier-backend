package com.kartier.infrastructure.stockage;

/**
 * Un fichier chiffré enregistré (pièce d'identité #8, message vocal #12) ne peut pas être relu : fichier absent,
 * altéré, déplacé sous une autre clé ou dans un autre coffre, ou clé de chiffrement différente de celle de son
 * écriture. C'est une panne d'exploitation (500), jamais une erreur du client : la cause est journalisée par le
 * stockage, sans la clé de chiffrement ni le contenu.
 */
public class DocumentIllisibleException extends RuntimeException {

    public DocumentIllisibleException(String message) {
        super(message);
    }

    public DocumentIllisibleException(String message, Throwable cause) {
        super(message, cause);
    }
}
