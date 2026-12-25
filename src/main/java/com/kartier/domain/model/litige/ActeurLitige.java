package com.kartier.domain.model.litige;

/**
 * Rôle d'un utilisateur dans un litige (#9), indépendant de son rôle dans la demande : l'auteur peut être le client
 * ou le prestataire, et la partie mise en cause est alors l'autre.
 */
public enum ActeurLitige {
    /** Le participant de la demande qui a ouvert le litige. */
    AUTEUR,
    /** L'autre participant de la demande, mis en cause par le litige. */
    DEFENDEUR,
    /** Un administrateur actif de Kartier : médiateur, puis arbitre. */
    ADMINISTRATEUR
}
