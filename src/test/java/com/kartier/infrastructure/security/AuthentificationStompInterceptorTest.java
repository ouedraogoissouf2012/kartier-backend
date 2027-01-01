package com.kartier.infrastructure.security;

import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.security.Principal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * CONNECT STOMP authentifié par le JWT de l'en-tête natif {@code Authorization} (#22) ; session revérifiée en base à chaque
 * SUBSCRIBE et SEND (#29).
 */
@ExtendWith(MockitoExtension.class)
class AuthentificationStompInterceptorTest {

    private static final RevendicationsJeton REVENDICATIONS =
        new RevendicationsJeton(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"), UserRole.CLIENT, 3);
    private static final Authentication SESSION =
        UsernamePasswordAuthenticationToken.authenticated(REVENDICATIONS, null, List.of());

    @Mock
    private AuthentificationParJeton authentification;

    @InjectMocks
    private AuthentificationStompInterceptor interceptor;

    private final MessageChannel canal = mock(MessageChannel.class);

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = StompCommand.class, names = {"CONNECT", "STOMP"})
    @DisplayName("CONNECT (ou son alias STOMP) avec un jeton admis : l'utilisateur de la session est l'authentification admise")
    void connectAuthentifie(StompCommand commande) {
        when(authentification.authentifier("jeton-valide")).thenReturn(Optional.of(SESSION));

        Message<?> resultat = interceptor.preSend(trame(commande, "Bearer jeton-valide", null), canal);

        StompHeaderAccessor entetes = MessageHeaderAccessor.getAccessor(resultat, StompHeaderAccessor.class);
        assertThat(entetes).isNotNull();
        assertThat(entetes.getUser()).isSameAs(SESSION);
        assertThat(entetes.getUser().getName()).isEqualTo(REVENDICATIONS.utilisateurId().toString());
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = StompCommand.class, names = {"CONNECT", "STOMP"})
    @DisplayName("CONNECT sans en-tête Authorization, ou pas « Bearer … » : refusé sans rien lire")
    void connectSansJeton(StompCommand commande) {
        assertThatThrownBy(() -> interceptor.preSend(trame(commande, null, null), canal))
            .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> interceptor.preSend(trame(commande, "Basic dXNlcjpwYXNz", null), canal))
            .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(authentification);
    }

    @Test
    @DisplayName("CONNECT avec un jeton non authentique (illisible, expiré) : refusé")
    void connectJetonInvalide() {
        when(authentification.authentifier("jeton-faux")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.CONNECT, "Bearer jeton-faux", null), canal))
            .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("CONNECT d'un compte désactivé ou d'un jeton révoqué : le refus du compte remonte (trame ERROR typée)")
    void connectRefuseParLeCompte() {
        when(authentification.authentifier("jeton-desactive")).thenThrow(new CompteDesactiveException());
        when(authentification.authentifier("jeton-revoque")).thenThrow(new SessionRevoqueeException());

        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.CONNECT, "Bearer jeton-desactive", null), canal))
            .isInstanceOf(CompteDesactiveException.class);
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.CONNECT, "Bearer jeton-revoque", null), canal))
            .isInstanceOf(SessionRevoqueeException.class);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = StompCommand.class, names = {"SUBSCRIBE", "SEND"})
    @DisplayName("SUBSCRIBE, SEND d'une session admise : revérifiée en base avec les revendications de son jeton, trame intacte")
    void sessionReverifiee(StompCommand commande) {
        Message<byte[]> trame = trame(commande, null, SESSION);

        assertThat(interceptor.preSend(trame, canal)).isSameAs(trame);
        verify(authentification).reverifier(REVENDICATIONS);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = StompCommand.class, names = {"SUBSCRIBE", "SEND"})
    @DisplayName("SUBSCRIBE, SEND d'une session dont le compte a été désactivé depuis le CONNECT : refusé")
    void sessionDesactiveeRefusee(StompCommand commande) {
        doThrow(new CompteDesactiveException()).when(authentification).reverifier(REVENDICATIONS);

        assertThatThrownBy(() -> interceptor.preSend(trame(commande, null, SESSION), canal))
            .isInstanceOf(CompteDesactiveException.class);
    }

    @Test
    @DisplayName("SUBSCRIBE sans session authentifiée, ou d'un autre type : laissé à l'autorisation, qui le refuse")
    void subscribeSansSession() {
        Message<byte[]> sansUtilisateur = trame(StompCommand.SUBSCRIBE, null, null);
        Principal autre = () -> "quelqu-un";
        Message<byte[]> autrePrincipal = trame(StompCommand.SUBSCRIBE, null, autre);

        assertThat(interceptor.preSend(sansUtilisateur, canal)).isSameAs(sansUtilisateur);
        assertThat(interceptor.preSend(autrePrincipal, canal)).isSameAs(autrePrincipal);
        verifyNoInteractions(authentification);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = StompCommand.class, names = {"DISCONNECT", "UNSUBSCRIBE", "ACK", "NACK"})
    @DisplayName("DISCONNECT, UNSUBSCRIBE, ACK, NACK : ni modifiés ni revérifiés")
    void autresTrames(StompCommand commande) {
        Message<byte[]> trame = trame(commande, null, SESSION);

        assertThat(interceptor.preSend(trame, canal)).isSameAs(trame);
        verifyNoInteractions(authentification);
    }

    private static Message<byte[]> trame(StompCommand commande, String authorization, Principal utilisateur) {
        StompHeaderAccessor entetes = StompHeaderAccessor.create(commande);
        if (authorization != null) {
            entetes.addNativeHeader("Authorization", authorization);
        }
        if (utilisateur != null) {
            entetes.setUser(utilisateur);
        }
        entetes.setSessionId("session-1");
        entetes.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], entetes.getMessageHeaders());
    }
}
