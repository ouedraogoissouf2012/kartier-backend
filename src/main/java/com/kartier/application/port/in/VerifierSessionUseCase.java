package com.kartier.application.port.in;

import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import com.kartier.domain.model.UserRole;

import java.util.Objects;
import java.util.UUID;

/**
 * Décide si un jeton authentique ouvre encore une session (#29, ADR 0010) : à chaque requête HTTP authentifiée et à chaque
 * trame STOMP CONNECT, SUBSCRIBE et SEND. L'état du compte est relu en base : le jeton ne fait foi ni de l'activation, ni du
 * rôle, ni de sa propre validité au-delà de sa signature et de son expiration.
 */
public interface VerifierSessionUseCase {

    /**
     * Revendications d'un jeton dont la signature et l'expiration sont déjà vérifiées.
     *
     * @param role          rôle affirmé par le jeton ; {@code null} s'il est absent ou inconnu
     * @param versionJetons version des jetons affirmée par le jeton ; {@code null} si elle est absente ou illisible (jeton
     *                      émis avant #29)
     */
    record Query(UUID utilisateurId, UserRole role, Integer versionJetons) {
        public Query {
            Objects.requireNonNull(utilisateurId, "utilisateurId");
        }
    }

    /**
     * @throws CompteDesactiveException le compte est désactivé (403)
     * @throws SessionRevoqueeException compte inconnu, ou jeton d'une autre version des jetons ou d'un autre rôle (401)
     */
    void execute(Query query);
}
