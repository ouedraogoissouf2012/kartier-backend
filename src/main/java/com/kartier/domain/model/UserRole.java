package com.kartier.domain.model;

public enum UserRole {
    CLIENT,
    PRESTATAIRE,
    ADMIN;

    /**
     * Rôles qu'un visiteur peut choisir lui-même en créant son compte. Un administrateur est
     * nommé, jamais auto-inscrit (#20).
     */
    public boolean estOuvertALInscription() {
        return this == CLIENT || this == PRESTATAIRE;
    }
}
