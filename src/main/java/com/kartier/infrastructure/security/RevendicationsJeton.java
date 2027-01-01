package com.kartier.infrastructure.security;

import com.kartier.application.port.in.VerifierSessionUseCase;
import com.kartier.domain.model.UserRole;

import java.security.Principal;
import java.util.Objects;
import java.util.UUID;

/**
 * Ce qu'affirme un jeton authentique, signature et expiration vérifiées par {@link JwtAdapter#lire} : son titulaire, le
 * rôle et la version des jetons du compte à l'émission ({@code null} si la revendication est absente ou illisible).
 *
 * <p>C'est aussi le principal de la session authentifiée, HTTP et STOMP : son nom est l'identifiant du titulaire, comme
 * avant #29 ({@code auth.getName()} dans les contrôleurs, nom d'utilisateur du registre STOMP). Une session STOMP garde ces
 * revendications pour les revérifier à chaque SUBSCRIBE ou SEND.
 */
public record RevendicationsJeton(UUID utilisateurId, UserRole role, Integer versionJetons) implements Principal {

    public RevendicationsJeton {
        Objects.requireNonNull(utilisateurId, "utilisateurId");
    }

    @Override
    public String getName() {
        return utilisateurId.toString();
    }

    VerifierSessionUseCase.Query verification() {
        return new VerifierSessionUseCase.Query(utilisateurId, role, versionJetons);
    }
}
