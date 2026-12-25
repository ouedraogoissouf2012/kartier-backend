package com.kartier.application.port.out;

/**
 * Coffre des pièces d'identité (#8). Le stockage attribue lui-même la clé, aléatoire et opaque : l'appelant ne
 * choisit jamais un nom (le nom d'origine du fichier n'atteint pas cette couche) et ne reçoit jamais d'URL.
 *
 * <p>Les écritures suivent la transaction de l'appelant, qui doit être active :
 * <ul>
 *   <li>un document enregistré dans une transaction annulée est effacé ;</li>
 *   <li>une suppression n'a lieu qu'après la validation de la transaction : si elle est annulée, le dossier, qui
 *       désigne toujours ce document, le retrouve.</li>
 * </ul>
 */
public interface StockageDocumentPort {

    /**
     * Enregistre le contenu sous une nouvelle clé aléatoire.
     *
     * @return la clé, à conserver dans le dossier
     * @throws IllegalStateException hors transaction
     */
    String enregistrer(byte[] contenu);

    /**
     * Contenu enregistré sous cette clé.
     *
     * @throws IllegalArgumentException si la clé n'a pas la forme d'une clé attribuée par ce stockage
     */
    byte[] lire(String cle);

    /**
     * Supprime le document à la validation de la transaction ; rien n'est supprimé si elle est annulée.
     *
     * @throws IllegalStateException hors transaction
     */
    void supprimer(String cle);
}
