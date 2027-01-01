package com.kartier.infrastructure.security;

import com.kartier.domain.exception.RefusMetierException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.authentication.Http403ForbiddenEntryPoint;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import java.io.IOException;

/**
 * Réponse de la sécurité à une requête anonyme sur un endpoint protégé (#29).
 *
 * <p>Si la requête portait un jeton authentique que le compte refuse ({@link JwtAuthenticationFilter}), ce refus est la
 * réponse : il est traduit par le gestionnaire central des erreurs ({@code GlobalExceptionHandler}), avec le même format, le
 * même code et le même identifiant de corrélation que toute autre erreur de l'API (ADR 0009). Sinon (aucun jeton, jeton
 * illisible ou expiré), la réponse reste celle d'avant : 403 sans corps, l'objet de #90.
 */
public final class PointEntreeAuthentification implements AuthenticationEntryPoint {

    private static final String REFUS = PointEntreeAuthentification.class.getName() + ".refus";

    private final HandlerExceptionResolver resolveurErreurs;
    private final AuthenticationEntryPoint sansRefus = new Http403ForbiddenEntryPoint();

    public PointEntreeAuthentification(HandlerExceptionResolver resolveurErreurs) {
        this.resolveurErreurs = resolveurErreurs;
    }

    /** Retient, pour cette requête, le refus d'un jeton authentique par le compte. */
    static void retenir(HttpServletRequest requete, RefusMetierException refus) {
        requete.setAttribute(REFUS, refus);
    }

    @Override
    public void commence(HttpServletRequest requete, HttpServletResponse reponse, AuthenticationException cause)
        throws IOException, ServletException {
        if (requete.getAttribute(REFUS) instanceof RefusMetierException refus) {
            ModelAndView traduit = resolveurErreurs.resolveException(requete, reponse, null, refus);
            if (traduit != null) {
                return;
            }
        }
        sansRefus.commence(requete, reponse, cause);
    }
}
