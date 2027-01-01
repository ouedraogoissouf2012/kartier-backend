package com.kartier.infrastructure.security;

import com.kartier.application.port.in.VerifierSessionUseCase;
import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Authentification par jeton, commune aux requêtes HTTP ({@link JwtAuthenticationFilter}) et aux sessions STOMP
 * ({@link AuthentificationStompInterceptor}) : le jeton doit être authentique ({@link JwtAdapter#lire}), puis ouvrir encore
 * une session d'après l'état du compte relu en base ({@link VerifierSessionUseCase}, #29).
 */
@Component
public class AuthentificationParJeton {

    private final JwtAdapter jwt;
    private final VerifierSessionUseCase verifierSession;

    public AuthentificationParJeton(JwtAdapter jwt, VerifierSessionUseCase verifierSession) {
        this.jwt = jwt;
        this.verifierSession = verifierSession;
    }

    /**
     * L'authentification du titulaire d'un jeton qui ouvre une session ; vide si le jeton n'est pas authentique (illisible,
     * autre clé, expiré) : la requête reste anonyme, comme avant #29.
     *
     * @throws CompteDesactiveException le compte est désactivé
     * @throws SessionRevoqueeException le jeton ne décrit plus le compte
     */
    public Optional<Authentication> authentifier(String jeton) {
        Optional<RevendicationsJeton> revendications = jwt.lire(jeton);
        revendications.ifPresent(this::reverifier);
        return revendications.map(AuthentificationParJeton::authentification);
    }

    /**
     * Revérifie en base des revendications déjà admises : une session STOMP établie au CONNECT, à chaque trame qui agit.
     *
     * @throws CompteDesactiveException le compte a été désactivé depuis
     * @throws SessionRevoqueeException le jeton de la session ne décrit plus le compte
     */
    public void reverifier(RevendicationsJeton revendications) {
        verifierSession.execute(revendications.verification());
    }

    /** Le rôle du jeton est celui du compte : la vérification vient de l'établir en base. */
    private static Authentication authentification(RevendicationsJeton revendications) {
        return UsernamePasswordAuthenticationToken.authenticated(revendications, null,
            List.of(new SimpleGrantedAuthority("ROLE_" + revendications.role().name())));
    }
}
