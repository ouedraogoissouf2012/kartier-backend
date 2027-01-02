package com.kartier.web.controller;

import com.kartier.application.port.in.LoginUserUseCase;
import com.kartier.application.port.in.RegisterUserUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.InvalidCredentialsException;
import com.kartier.domain.model.UserRole;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import com.kartier.application.securite.GardeTentativesConnexion;
import com.kartier.application.securite.LimiteurTentativesConnexion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP de la limitation des tentatives de connexion (#35), avec la vraie configuration de sécurité, le
 * vrai gestionnaire d'erreurs, un vrai limiteur à horloge figée et une vraie garde ; seul le use case est simulé.
 * Trois échecs sont tolérés ici, pour que le test reste lisible.
 */
@WebMvcTest(controllers = AuthController.class)
@Import({SecurityConfig.class, AuthControllerLimitationTest.LimiteurDeTest.class})
class AuthControllerLimitationTest {

    private static final String CONNEXION = "/api/v1/auth/login";
    private static final int MAX = 3;
    private static final Duration FENETRE = Duration.ofMinutes(15);

    @TestConfiguration
    static class LimiteurDeTest {

        @Bean
        Clock horloge() {
            return Clock.fixed(Instant.parse("2027-01-02T10:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        LimiteurTentativesConnexion limiteur(Clock horloge) {
            return new LimiteurTentativesConnexion(MAX, FENETRE, horloge, 1_000);
        }

        @Bean
        GardeTentativesConnexion garde(LimiteurTentativesConnexion limiteur) {
            return new GardeTentativesConnexion(limiteur);
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockBean
    private RegisterUserUseCase registerUserUseCase;

    @MockBean
    private LoginUserUseCase loginUserUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    private ResultActions connecter(String email, String ip) throws Exception {
        return mvc.perform(post(CONNEXION)
            .with(requete -> {
                requete.setRemoteAddr(ip);
                return requete;
            })
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"mot-de-passe-de-test\"}"));
    }

    @Test
    @DisplayName("au-delà du seuil d'échecs, la connexion est refusée en 429 avec Retry-After")
    void seuilAtteint() throws Exception {
        when(loginUserUseCase.execute(any())).thenThrow(new InvalidCredentialsException());

        for (int tentative = 1; tentative <= MAX; tentative++) {
            connecter("victime@exemple.test", "203.0.113.7").andExpect(status().isUnauthorized());
        }

        connecter("victime@exemple.test", "203.0.113.7")
            .andExpect(status().isTooManyRequests())
            .andExpect(header().string(HttpHeaders.RETRY_AFTER, String.valueOf(FENETRE.toSeconds())))
            .andExpect(jsonPath("$.code").value("TROP_DE_TENTATIVES_CONNEXION"));

        // Le use case n'est plus appelé une fois la clé bloquée : c'est tout l'intérêt de la limitation.
        verify(loginUserUseCase, times(MAX)).execute(any());
    }

    @Test
    @DisplayName("le refus ne révèle ni l'adresse IP ni le compte visé")
    void aucuneFuite() throws Exception {
        when(loginUserUseCase.execute(any())).thenThrow(new InvalidCredentialsException());
        for (int tentative = 1; tentative <= MAX; tentative++) {
            connecter("cible@exemple.test", "203.0.113.9").andExpect(status().isUnauthorized());
        }

        connecter("cible@exemple.test", "203.0.113.9")
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.message", org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("203.0.113.9"))))
            .andExpect(jsonPath("$.message", org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("cible@exemple.test"))));
    }

    @Test
    @DisplayName("une autre adresse IP reste bloquée par la clé du compte visé : un botnet ne contourne pas")
    void compteBloqueMemeDepuisUneAutreIp() throws Exception {
        when(loginUserUseCase.execute(any())).thenThrow(new InvalidCredentialsException());
        for (int tentative = 1; tentative <= MAX; tentative++) {
            connecter("vise@exemple.test", "203.0.113." + tentative).andExpect(status().isUnauthorized());
        }

        connecter("vise@exemple.test", "198.51.100.42").andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("un autre compte depuis la même IP reste bloqué : un balayage de comptes ne contourne pas")
    void ipBloqueeMemeVersUnAutreCompte() throws Exception {
        when(loginUserUseCase.execute(any())).thenThrow(new InvalidCredentialsException());
        for (int tentative = 1; tentative <= MAX; tentative++) {
            connecter("compte" + tentative + "@exemple.test", "203.0.113.200").andExpect(status().isUnauthorized());
        }

        connecter("autre@exemple.test", "203.0.113.200").andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("une connexion réussie remet les compteurs à zéro")
    void succesRemetAZero() throws Exception {
        when(loginUserUseCase.execute(any()))
            .thenThrow(new InvalidCredentialsException())
            .thenThrow(new InvalidCredentialsException())
            .thenReturn(new LoginUserUseCase.Result(
                "jeton", UUID.randomUUID().toString(), "Nom", "ok@exemple.test", UserRole.CLIENT))
            .thenThrow(new InvalidCredentialsException());

        connecter("ok@exemple.test", "203.0.113.50").andExpect(status().isUnauthorized());
        connecter("ok@exemple.test", "203.0.113.50").andExpect(status().isUnauthorized());
        connecter("ok@exemple.test", "203.0.113.50").andExpect(status().isOk());
        // Sans remise à zéro, ce quatrième appel tomberait sur le seuil ; il doit repartir d'un compteur vierge.
        connecter("ok@exemple.test", "203.0.113.50").andExpect(status().isUnauthorized());
    }
}
