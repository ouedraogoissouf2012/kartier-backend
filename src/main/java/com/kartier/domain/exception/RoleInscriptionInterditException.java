package com.kartier.domain.exception;

import com.kartier.domain.model.UserRole;

/** Rôle demandé à l'inscription qui n'est pas ouvert aux visiteurs (ex. ADMIN, #20). */
public class RoleInscriptionInterditException extends SaisieInvalideException {
    public RoleInscriptionInterditException(UserRole role) {
        super(CodeRefus.ROLE_INSCRIPTION_INTERDIT, "Le rôle " + role + " ne peut pas être choisi à l'inscription");
    }
}
