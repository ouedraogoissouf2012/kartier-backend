package com.kartier.web.dto.request;

import com.kartier.domain.model.UserRole;

/**
 * Rôles acceptés par l'inscription publique. Type dédié plutôt que {@link UserRole} : la valeur
 * {@code ADMIN} n'existe pas pour l'API, ni dans le JSON accepté ni dans la documentation OpenAPI (#20).
 */
public enum RoleInscription {
    CLIENT(UserRole.CLIENT),
    PRESTATAIRE(UserRole.PRESTATAIRE);

    private final UserRole role;

    RoleInscription(UserRole role) {
        this.role = role;
    }

    public UserRole versRole() {
        return role;
    }
}
