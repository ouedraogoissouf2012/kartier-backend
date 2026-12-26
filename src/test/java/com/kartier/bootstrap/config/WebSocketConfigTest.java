package com.kartier.bootstrap.config;

import com.kartier.infrastructure.security.AuthentificationStompInterceptor;
import com.kartier.web.websocket.AutorisationStompInterceptor;
import com.kartier.web.websocket.ErreursStomp;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Origines WebSocket configurables, jamais « * » (#22). */
class WebSocketConfigTest {

    @Test
    @DisplayName("les origines configurées sont retenues, espaces et entrées vides ignorés")
    void originesRetenues() {
        assertThat(WebSocketConfig.originesAutorisees(new String[]{" https://kartier.app", "", "https://admin.kartier.app "}))
            .containsExactly("https://kartier.app", "https://admin.kartier.app");
    }

    @ParameterizedTest
    @ValueSource(strings = {"*", " * "})
    @DisplayName("« * » est refusé au démarrage, même accompagné d'autres origines")
    void etoileRefusee(String etoile) {
        assertThatThrownBy(() -> WebSocketConfig.originesAutorisees(new String[]{"https://kartier.app", etoile}))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("*");
    }

    @Test
    @DisplayName("les trames entrantes passent par l'authentification PUIS par l'autorisation")
    void intercepteursDansLOrdre() {
        AuthentificationStompInterceptor authentification = mock(AuthentificationStompInterceptor.class);
        AutorisationStompInterceptor autorisation = mock(AutorisationStompInterceptor.class);

        WebSocketConfig config = new WebSocketConfig(authentification, autorisation, new String[]{"https://kartier.app"});

        assertThat(config.intercepteursEntrants()).containsExactly(authentification, autorisation);
    }

    @Test
    @DisplayName("une trame refusée reçoit une trame ERROR typée (message et code du refus, #29)")
    void erreursTypees() {
        StompEndpointRegistry registre = mock(StompEndpointRegistry.class, RETURNS_DEEP_STUBS);
        WebSocketConfig config = new WebSocketConfig(mock(AuthentificationStompInterceptor.class),
            mock(AutorisationStompInterceptor.class), new String[]{"https://kartier.app"});

        config.registerStompEndpoints(registre);

        verify(registre).setErrorHandler(any(ErreursStomp.class));
    }

    @Test
    @DisplayName("aucune origine configurée : refus au démarrage plutôt qu'un WebSocket inutilisable")
    void aucuneOrigine() {
        assertThatThrownBy(() -> WebSocketConfig.originesAutorisees(new String[]{"", " "}))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> WebSocketConfig.originesAutorisees(null))
            .isInstanceOf(IllegalStateException.class);
    }
}
