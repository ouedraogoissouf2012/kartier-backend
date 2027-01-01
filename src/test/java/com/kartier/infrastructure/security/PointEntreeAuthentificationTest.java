package com.kartier.infrastructure.security;

import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Réponse de la sécurité à une requête anonyme sur un endpoint protégé (#29). */
class PointEntreeAuthentificationTest {

    private final HandlerExceptionResolver resolveur = mock(HandlerExceptionResolver.class);
    private final PointEntreeAuthentification pointEntree = new PointEntreeAuthentification(resolveur);
    private final MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/api/v1/users/me");
    private final MockHttpServletResponse reponse = new MockHttpServletResponse();
    private final InsufficientAuthenticationException anonyme = new InsufficientAuthenticationException("anonyme");

    @Test
    @DisplayName("refus retenu (compte désactivé) : traduit par le gestionnaire central des erreurs, rien d'autre n'est écrit")
    void refusRetenuTraduit() throws Exception {
        CompteDesactiveException refus = new CompteDesactiveException();
        PointEntreeAuthentification.retenir(requete, refus);
        when(resolveur.resolveException(any(), any(), any(), any())).thenReturn(new ModelAndView());

        pointEntree.commence(requete, reponse, anonyme);

        verify(resolveur).resolveException(eq(requete), eq(reponse), isNull(), eq(refus));
        assertThat(reponse.getStatus()).as("statut laissé au gestionnaire central").isEqualTo(200);
        assertThat(reponse.getErrorMessage()).isNull();
    }

    @Test
    @DisplayName("aucun refus retenu (sans jeton, jeton illisible ou expiré) : 403 de Spring, inchangé (#90)")
    void sansRefusInchange() throws Exception {
        pointEntree.commence(requete, reponse, anonyme);

        verifyNoInteractions(resolveur);
        assertThat(reponse.getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("refus que le gestionnaire central ne traduit pas : 403 de Spring plutôt qu'une réponse vide")
    void refusNonTraduit() throws Exception {
        PointEntreeAuthentification.retenir(requete, new SessionRevoqueeException());

        pointEntree.commence(requete, reponse, anonyme);

        assertThat(reponse.getStatus()).isEqualTo(403);
    }
}
