package com.kartier.infrastructure.security;

import com.kartier.domain.exception.RefusMetierException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;

/**
 * Authentifie une requête par le JWT de l'en-tête {@code Authorization: Bearer …}. Depuis #29, l'état du compte est relu en
 * base à chaque requête ({@link AuthentificationParJeton}) : le jeton d'un compte désactivé, ou qui ne décrit plus le compte,
 * n'authentifie plus rien.
 *
 * <ul>
 *   <li>Jeton absent ou non authentique (illisible, autre clé, expiré) : requête anonyme, comportement inchangé (#90).</li>
 *   <li>Session refusée par le compte : requête anonyme, et le refus est retenu pour {@link PointEntreeAuthentification}.
 *       Un endpoint protégé répond ce refus (403 {@code COMPTE_DESACTIVE}, 401 {@code SESSION_REVOQUEE}) ; un endpoint
 *       public reste accessible : les clients web et mobile joignent le jeton enregistré à toutes leurs requêtes, connexion
 *       comprise, et un jeton périmé ne doit pas empêcher de se reconnecter.</li>
 *   <li>Panne pendant la vérification (base injoignable…) : erreur interne journalisée (500, ADR 0009), jamais une requête
 *       authentifiée faute d'avoir pu vérifier.</li>
 * </ul>
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String PREFIXE = "Bearer ";

    private final AuthentificationParJeton authentification;
    private final HandlerExceptionResolver resolveurErreurs;

    public JwtAuthenticationFilter(AuthentificationParJeton authentification,
                                   @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolveurErreurs) {
        this.authentification = authentification;
        this.resolveurErreurs = resolveurErreurs;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {

        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (authHeader == null || !authHeader.startsWith(PREFIXE)) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            authentification.authentifier(authHeader.substring(PREFIXE.length()))
                .ifPresent(authentifie -> SecurityContextHolder.getContext().setAuthentication(authentifie));
        } catch (RefusMetierException refus) {
            PointEntreeAuthentification.retenir(request, refus);
        } catch (RuntimeException panne) {
            resolveurErreurs.resolveException(request, response, null, panne);
            return;
        }

        filterChain.doFilter(request, response);
    }
}
