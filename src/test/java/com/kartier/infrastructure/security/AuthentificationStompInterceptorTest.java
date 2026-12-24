package com.kartier.infrastructure.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** CONNECT STOMP authentifié par le JWT de l'en-tête natif {@code Authorization} (#22). */
@ExtendWith(MockitoExtension.class)
class AuthentificationStompInterceptorTest {

    private static final String UTILISATEUR = "aaaaaaaa-0000-0000-0000-000000000001";

    @Mock
    private JwtAdapter jwtAdapter;

    @InjectMocks
    private AuthentificationStompInterceptor interceptor;

    private final MessageChannel canal = mock(MessageChannel.class);

    @Test
    @DisplayName("CONNECT avec un jeton valide : l'utilisateur de la session STOMP est le sujet du jeton")
    void connectAuthentifie() {
        when(jwtAdapter.isTokenValid("jeton-valide")).thenReturn(true);
        when(jwtAdapter.extractUserId("jeton-valide")).thenReturn(UTILISATEUR);

        Message<?> resultat = interceptor.preSend(trame(StompCommand.CONNECT, "Bearer jeton-valide"), canal);

        StompHeaderAccessor entetes = MessageHeaderAccessor.getAccessor(resultat, StompHeaderAccessor.class);
        assertThat(entetes).isNotNull();
        assertThat(entetes.getUser()).isNotNull();
        assertThat(entetes.getUser().getName()).isEqualTo(UTILISATEUR);
    }

    @Test
    @DisplayName("CONNECT sans en-tête Authorization : refusé")
    void connectSansJeton() {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.CONNECT, null), canal))
            .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(jwtAdapter);
    }

    @Test
    @DisplayName("trame STOMP (alias de CONNECT en STOMP 1.2) sans jeton : refusée elle aussi")
    void aliasStompSansJeton() {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.STOMP, null), canal))
            .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("trame STOMP avec un jeton valide : authentifiée comme un CONNECT")
    void aliasStompAuthentifie() {
        when(jwtAdapter.isTokenValid("jeton-valide")).thenReturn(true);
        when(jwtAdapter.extractUserId("jeton-valide")).thenReturn(UTILISATEUR);

        Message<?> resultat = interceptor.preSend(trame(StompCommand.STOMP, "Bearer jeton-valide"), canal);

        assertThat(MessageHeaderAccessor.getAccessor(resultat, StompHeaderAccessor.class).getUser().getName())
            .isEqualTo(UTILISATEUR);
    }

    @Test
    @DisplayName("CONNECT avec un en-tête qui n'est pas « Bearer … » : refusé")
    void connectMalForme() {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.CONNECT, "Basic dXNlcjpwYXNz"), canal))
            .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(jwtAdapter);
    }

    @Test
    @DisplayName("CONNECT avec un jeton invalide ou expiré : refusé")
    void connectJetonInvalide() {
        when(jwtAdapter.isTokenValid("jeton-faux")).thenReturn(false);

        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.CONNECT, "Bearer jeton-faux"), canal))
            .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("les autres trames passent sans être modifiées ni réauthentifiées")
    void autresTrames() {
        Message<byte[]> abonnement = trame(StompCommand.SUBSCRIBE, null);

        assertThat(interceptor.preSend(abonnement, canal)).isSameAs(abonnement);
        verifyNoInteractions(jwtAdapter);
    }

    private static Message<byte[]> trame(StompCommand commande, String authorization) {
        StompHeaderAccessor entetes = StompHeaderAccessor.create(commande);
        if (authorization != null) {
            entetes.addNativeHeader("Authorization", authorization);
        }
        entetes.setSessionId("session-1");
        entetes.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], entetes.getMessageHeaders());
    }
}
