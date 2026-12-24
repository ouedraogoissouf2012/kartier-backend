package com.kartier.web.websocket;

import com.kartier.application.port.in.CheckConversationAccessUseCase.Query;
import com.kartier.domain.exception.AccesConversationRefuseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Autorisation des trames STOMP entrantes (#22) : abonnement au seul topic d'une conversation dont on est
 * participant ; aucune trame SEND (aucun @MessageMapping n'existe, et un SEND vers /topic serait diffusé
 * tel quel par le broker à tous les abonnés).
 */
class AutorisationStompInterceptorTest {

    private static final UUID CONVERSATION = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID PARTICIPANT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID TIERS = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");

    private final List<Query> verifications = new ArrayList<>();
    private final MessageChannel canal = mock(MessageChannel.class);
    private AutorisationStompInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new AutorisationStompInterceptor(query -> {
            verifications.add(query);
            if (!query.userId().equals(PARTICIPANT)) {
                throw new AccesConversationRefuseException();
            }
        });
    }

    @Test
    @DisplayName("un participant s'abonne au topic de sa conversation")
    void participantAbonne() {
        Message<byte[]> abonnement = trame(StompCommand.SUBSCRIBE, "/topic/conversation." + CONVERSATION, PARTICIPANT);

        assertThat(interceptor.preSend(abonnement, canal)).isSameAs(abonnement);
        assertThat(verifications).containsExactly(new Query(CONVERSATION, PARTICIPANT));
    }

    @Test
    @DisplayName("un tiers ne peut pas écouter la conversation d'autrui")
    void tiersRefuse() {
        assertThatThrownBy(() -> interceptor.preSend(
            trame(StompCommand.SUBSCRIBE, "/topic/conversation." + CONVERSATION, TIERS), canal))
            .isInstanceOf(AccesConversationRefuseException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/topic/conversation.pas-un-uuid",
        "/topic/conversation.cccccccc-0000-0000-0000-000000000003.extra",
        "/topic/conversation.",
        "/topic/autre",
        "/topic/conversation.*",
        "/queue/notifications",
        "/user/queue/messages",
    })
    @DisplayName("toute autre destination d'abonnement est refusée, sans consulter les conversations")
    void destinationInconnueRefusee(String destination) {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.SUBSCRIBE, destination, PARTICIPANT), canal))
            .isInstanceOf(AccessDeniedException.class);
        assertThat(verifications).isEmpty();
    }

    @Test
    @DisplayName("abonnement sans destination : refusé")
    void sansDestination() {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.SUBSCRIBE, null, PARTICIPANT), canal))
            .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("abonnement d'une session non authentifiée : refusé")
    void sansUtilisateur() {
        assertThatThrownBy(() -> interceptor.preSend(
            trame(StompCommand.SUBSCRIBE, "/topic/conversation." + CONVERSATION, null), canal))
            .isInstanceOf(AccessDeniedException.class);
        assertThat(verifications).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/topic/conversation.cccccccc-0000-0000-0000-000000000003", "/app/chat", "/queue/x"})
    @DisplayName("aucun SEND client n'est accepté, même vers sa propre conversation (injection via le broker)")
    void sendRefuse(String destination) {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.SEND, destination, PARTICIPANT), canal))
            .isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = {"CONNECT", "STOMP", "DISCONNECT", "UNSUBSCRIBE", "ACK", "NACK"})
    @DisplayName("les trames de gestion de session passent sans contrôle de conversation")
    void tramesDeSession(StompCommand commande) {
        Message<byte[]> trame = trame(commande, null, PARTICIPANT);

        assertThat(interceptor.preSend(trame, canal)).isSameAs(trame);
        assertThat(verifications).isEmpty();
    }

    private static Message<byte[]> trame(StompCommand commande, String destination, UUID utilisateur) {
        StompHeaderAccessor entetes = StompHeaderAccessor.create(commande);
        if (destination != null) {
            entetes.setDestination(destination);
        }
        if (utilisateur != null) {
            Principal principal = new UsernamePasswordAuthenticationToken(utilisateur.toString(), null, List.of());
            entetes.setUser(principal);
        }
        entetes.setSessionId("session-1");
        entetes.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], entetes.getMessageHeaders());
    }
}
