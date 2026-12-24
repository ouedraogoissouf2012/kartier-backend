package com.kartier.domain.model;

import java.util.UUID;

/**
 * Message destiné à un utilisateur, indépendant du canal qui le délivre
 * (in-app aujourd'hui ; push, SMS, WhatsApp demain — issue #39).
 *
 * <p>Les longueurs maximales reprennent les contraintes de la table {@code notifications}
 * (migration V11) : une notification invalide est refusée à sa création plutôt qu'à
 * l'écriture en base.
 */
public record Notification(UUID destinataireId, String titre, String message) {

    public static final int TITRE_LONGUEUR_MAX = 150;
    public static final int MESSAGE_LONGUEUR_MAX = 500;

    public Notification {
        if (destinataireId == null) {
            throw new IllegalArgumentException("Le destinataire d'une notification est obligatoire");
        }
        exigerTexte("titre", titre, TITRE_LONGUEUR_MAX);
        exigerTexte("message", message, MESSAGE_LONGUEUR_MAX);
    }

    private static void exigerTexte(String champ, String valeur, int longueurMax) {
        if (valeur == null || valeur.isBlank()) {
            throw new IllegalArgumentException("Le " + champ + " d'une notification est obligatoire");
        }
        if (valeur.length() > longueurMax) {
            throw new IllegalArgumentException(
                "Le " + champ + " d'une notification dépasse " + longueurMax + " caractères (" + valeur.length() + ")");
        }
    }
}
