package com.kartier.bootstrap.config;

import com.kartier.infrastructure.security.AuthentificationStompInterceptor;
import com.kartier.web.websocket.AutorisationStompInterceptor;
import com.kartier.web.websocket.ErreursStomp;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.StompWebSocketEndpointRegistration;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Point d'entrée {@code /ws} et intercepteurs STOMP. Les origines de la poignée de main sont celles du CORS de l'API (#34),
 * validées au démarrage par {@link OriginesNavigateur} (jamais « * », #22 ; voir {@code OriginesNavigateurTest}).
 */
class WebSocketConfigTest {

    private static final OriginesNavigateur ORIGINES =
        new OriginesNavigateur(List.of("https://admin.exemple.ci", "https://app.exemple.ci"), true);

    @Test
    @DisplayName("la poignée de main de /ws n'accepte que les origines de la configuration, à l'identique (pas de motif)")
    void originesDeLaPoigneeDeMain() {
        StompEndpointRegistry registre = mock(StompEndpointRegistry.class);
        StompWebSocketEndpointRegistration ws = mock(StompWebSocketEndpointRegistration.class, RETURNS_SELF);
        when(registre.addEndpoint("/ws")).thenReturn(ws);

        new WebSocketConfig(mock(AuthentificationStompInterceptor.class), mock(AutorisationStompInterceptor.class), ORIGINES)
            .registerStompEndpoints(registre);

        verify(ws).setAllowedOrigins("https://admin.exemple.ci", "https://app.exemple.ci");
        verify(ws, never()).setAllowedOriginPatterns(any(String[].class));
        verify(ws).withSockJS();
    }

    @Test
    @DisplayName("les trames entrantes passent par l'authentification PUIS par l'autorisation")
    void intercepteursDansLOrdre() {
        AuthentificationStompInterceptor authentification = mock(AuthentificationStompInterceptor.class);
        AutorisationStompInterceptor autorisation = mock(AutorisationStompInterceptor.class);

        WebSocketConfig config = new WebSocketConfig(authentification, autorisation, ORIGINES);

        assertThat(config.intercepteursEntrants()).containsExactly(authentification, autorisation);
    }

    @Test
    @DisplayName("une trame refusée reçoit une trame ERROR typée (message et code du refus, #29)")
    void erreursTypees() {
        StompEndpointRegistry registre = mock(StompEndpointRegistry.class, RETURNS_DEEP_STUBS);
        WebSocketConfig config = new WebSocketConfig(mock(AuthentificationStompInterceptor.class),
            mock(AutorisationStompInterceptor.class), ORIGINES);

        config.registerStompEndpoints(registre);

        verify(registre).setErrorHandler(any(ErreursStomp.class));
    }
}
