package com.kartier.infrastructure.security;

import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import com.kartier.domain.model.UserRole;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Filtre HTTP (#29) : un jeton admis authentifie ; un jeton refusé par son compte laisse la requête anonyme et retient le
 * refus pour le point d'entrée ; une panne pendant la vérification devient une erreur interne, jamais une authentification.
 */
class JwtAuthenticationFilterTest {

    private static final Authentication ADMIS = UsernamePasswordAuthenticationToken.authenticated(
        new RevendicationsJeton(UUID.randomUUID(), UserRole.CLIENT, 1), null, List.of());

    private final AuthentificationParJeton authentification = mock(AuthentificationParJeton.class);
    private final HandlerExceptionResolver resolveur = mock(HandlerExceptionResolver.class);
    private final JwtAuthenticationFilter filtre = new JwtAuthenticationFilter(authentification, resolveur);

    private final MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/api/v1/users/me");
    private final MockHttpServletResponse reponse = new MockHttpServletResponse();
    private final MockFilterChain chaine = new MockFilterChain();

    @AfterEach
    void viderLeContexte() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("jeton admis : requête authentifiée, la chaîne continue")
    void jetonAdmis() throws Exception {
        requete.addHeader("Authorization", "Bearer jeton-admis");
        when(authentification.authentifier("jeton-admis")).thenReturn(Optional.of(ADMIS));

        filtre.doFilter(requete, reponse, chaine);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(ADMIS);
        assertThat(chaine.getRequest()).isSameAs(requete);
    }

    @ParameterizedTest(name = "« {0} »")
    @ValueSource(strings = {"", "Basic dXNlcjpwYXNz", "bearer jeton"})
    @DisplayName("sans en-tête Bearer : requête anonyme, rien n'est lu, la chaîne continue")
    void sansJeton(String entete) throws Exception {
        if (!entete.isEmpty()) {
            requete.addHeader("Authorization", entete);
        }

        filtre.doFilter(requete, reponse, chaine);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chaine.getRequest()).isSameAs(requete);
        verifyNoInteractions(authentification, resolveur);
    }

    @Test
    @DisplayName("jeton non authentique : requête anonyme, aucun refus retenu (réponse inchangée, #90)")
    void jetonNonAuthentique() throws Exception {
        requete.addHeader("Authorization", "Bearer jeton-faux");
        when(authentification.authentifier("jeton-faux")).thenReturn(Optional.empty());

        filtre.doFilter(requete, reponse, chaine);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chaine.getRequest()).isSameAs(requete);
        assertThat(refusRetenu()).isFalse();
    }

    @Test
    @DisplayName("compte désactivé : requête anonyme, refus retenu, la chaîne continue (un endpoint public reste accessible)")
    void compteDesactive() throws Exception {
        requete.addHeader("Authorization", "Bearer jeton-desactive");
        CompteDesactiveException refus = new CompteDesactiveException();
        when(authentification.authentifier("jeton-desactive")).thenThrow(refus);

        filtre.doFilter(requete, reponse, chaine);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chaine.getRequest()).isSameAs(requete);
        verifyNoInteractions(resolveur);
        assertThat(refusRetenu()).isTrue();
        // Le point d'entrée répond ce refus-là, et pas le 403 vide d'une requête sans jeton.
        new PointEntreeAuthentification(resolveur).commence(requete, reponse, null);
        verify(resolveur).resolveException(eq(requete), eq(reponse), isNull(), eq(refus));
    }

    @Test
    @DisplayName("jeton révoqué : même traitement, avec son propre refus")
    void jetonRevoque() throws Exception {
        requete.addHeader("Authorization", "Bearer jeton-revoque");
        SessionRevoqueeException refus = new SessionRevoqueeException();
        when(authentification.authentifier("jeton-revoque")).thenThrow(refus);

        filtre.doFilter(requete, reponse, chaine);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chaine.getRequest()).isSameAs(requete);
        new PointEntreeAuthentification(resolveur).commence(requete, reponse, null);
        verify(resolveur).resolveException(eq(requete), eq(reponse), isNull(), eq(refus));
    }

    @Test
    @DisplayName("panne pendant la vérification (base injoignable) : erreur interne par le gestionnaire central, chaîne arrêtée")
    void panne() throws Exception {
        requete.addHeader("Authorization", "Bearer jeton");
        IllegalStateException panne = new IllegalStateException("base injoignable");
        when(authentification.authentifier("jeton")).thenThrow(panne);
        FilterChain chaineSurveillee = mock(FilterChain.class);

        filtre.doFilter(requete, reponse, chaineSurveillee);

        verify(resolveur).resolveException(eq(requete), eq(reponse), isNull(), eq(panne));
        verify(chaineSurveillee, never()).doFilter(any(), any());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    /** Le point d'entrée traduit-il un refus retenu ? Sans refus, il répond le 403 de Spring (aucun appel au résolveur). */
    private boolean refusRetenu() throws Exception {
        HandlerExceptionResolver espion = mock(HandlerExceptionResolver.class);
        when(espion.resolveException(any(), any(), any(), any())).thenReturn(new ModelAndView());
        new PointEntreeAuthentification(espion).commence(requete, new MockHttpServletResponse(), null);
        return !mockingDetails(espion).getInvocations().isEmpty();
    }
}
