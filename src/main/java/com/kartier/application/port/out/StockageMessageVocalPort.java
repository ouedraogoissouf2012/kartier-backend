package com.kartier.application.port.out;

/**
 * Stockage privé des fichiers des messages vocaux (#12). Le stockage attribue lui-même la clé, aléatoire et opaque :
 * l'appelant ne choisit jamais un nom (le nom d'origine du fichier n'atteint pas cette couche) et ne reçoit jamais
 * d'URL.
 *
 * <p>Un fichier enregistré suit la transaction de l'appelant, qui doit être active : si elle est annulée (par exemple
 * parce que l'enregistrement du message échoue), le fichier est effacé.
 */
public interface StockageMessageVocalPort {

    /**
     * Enregistre le contenu sous une nouvelle clé aléatoire.
     *
     * @return la clé, à conserver dans le message
     * @throws IllegalStateException hors transaction
     */
    String enregistrer(byte[] contenu);

    /**
     * Contenu enregistré sous cette clé.
     *
     * @throws IllegalArgumentException si la clé n'a pas la forme d'une clé attribuée par ce stockage
     */
    byte[] lire(String cle);
}
