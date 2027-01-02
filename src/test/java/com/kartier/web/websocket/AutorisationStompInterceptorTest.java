package com.kartier.web.websocket;

import com.kartier.application.port.in.CheckConversationAccessUseCase.Query;
import com.kartier.application.port.in.CheckSessionVideoAccessUseCase;
import com.kartier.application.port.in.CheckSuiviAccessUseCase;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.exception.AccesSuiviRefuseException;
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
 * Autorisation des trames STOMP entrantes, par liste blanche (#22, #11) :
 * <ul>
 *   <li>{@code /topic/conversation.{uuid}} pour un participant de la conversation ;</li>
 *   <li>{@code /topic/tracking.{uuid}} pour le client de la demande (suivi GPS du prestataire) ;</li>
 *   <li>{@code /topic/video.{uuid}} pour les deux participants d'une consultation vidéo (#40) ;</li>
 *   <li>aucune autre destination, ni variante (suffixe, joker, majuscules, autre séparateur) ;</li>
 *   <li>aucune trame SEND (aucun @MessageMapping n'existe, et un SEND vers /topic serait diffusé tel quel par le
 *       broker à tous les abonnés).</li>
 * </ul>
 */
class AutorisationStompInterceptorTest {

    private static final UUID CONVERSATION = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-00000000000d");
    private static final UUID SESSION_VIDEO = UUID.fromString("eeeeeeee-0000-0000-0000-00000000000e");
    private static final UUID PARTICIPANT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID TIERS = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");

    private final List<Query> verifications = new ArrayList<>();
    private final List<CheckSuiviAccessUseCase.Query> verificationsSuivi = new ArrayList<>();
    private final List<CheckSessionVideoAccessUseCase.Query> verificationsVideo = new ArrayList<>();
    private final MessageChannel canal = mock(MessageChannel.class);
    private AutorisationStompInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new AutorisationStompInterceptor(
            query -> {
                verifications.add(query);
                if (!query.userId().equals(PARTICIPANT)) {
                    throw new AccesConversationRefuseException();
                }
            },
            query -> {
                verificationsSuivi.add(query);
                if (!query.userId().equals(PARTICIPANT)) {
                    throw AccesSuiviRefuseException.demandeInaccessible();
                }
            },
            query -> {
                verificationsVideo.add(query);
                if (!query.userId().equals(PARTICIPANT)) {
                    throw AccesSessionVideoRefuseException.sessionInaccessible();
                }
            });
    }

    @Test
    @DisplayName("un participant s'abonne au topic de sa conversation (sans consulter le suivi)")
    void participantAbonne() {
        Message<byte[]> abonnement = trame(StompCommand.SUBSCRIBE, "/topic/conversation." + CONVERSATION, PARTICIPANT);

        assertThat(interceptor.preSend(abonnement, canal)).isSameAs(abonnement);
        assertThat(verifications).containsExactly(new Query(CONVERSATION, PARTICIPANT));
        assertThat(verificationsSuivi).isEmpty();
    }

    @Test
    @DisplayName("un tiers ne peut pas écouter la conversation d'autrui")
    void tiersRefuse() {
        assertThatThrownBy(() -> interceptor.preSend(
            trame(StompCommand.SUBSCRIBE, "/topic/conversation." + CONVERSATION, TIERS), canal))
            .isInstanceOf(AccesConversationRefuseException.class);
    }

    @Test
    @DisplayName("suivi GPS : l'abonnement à /topic/tracking.{demande} est contrôlé par le use case du suivi, et lui seul")
    void abonnementAuSuivi() {
        Message<byte[]> abonnement = trame(StompCommand.SUBSCRIBE, DestinationSuivi.de(DEMANDE), PARTICIPANT);

        assertThat(interceptor.preSend(abonnement, canal)).isSameAs(abonnement);
        assertThat(verificationsSuivi).containsExactly(new CheckSuiviAccessUseCase.Query(DEMANDE, PARTICIPANT));
        assertThat(verifications).isEmpty();
        assertThat(verificationsVideo).isEmpty();
    }

    @Test
    @DisplayName("suivi GPS : un utilisateur refusé par le use case ne s'abonne pas")
    void suiviRefuse() {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.SUBSCRIBE, DestinationSuivi.de(DEMANDE), TIERS), canal))
            .isInstanceOf(AccesSuiviRefuseException.class);
        assertThat(verificationsSuivi).containsExactly(new CheckSuiviAccessUseCase.Query(DEMANDE, TIERS));
    }

    @Test
    @DisplayName("consultation video : les deux participants s'abonnent a /topic/video.{session}, controle par son use case")
    void abonnementALaConsultationVideo() {
        Message<byte[]> abonnement = trame(StompCommand.SUBSCRIBE, DestinationVideo.de(SESSION_VIDEO), PARTICIPANT);

        assertThat(interceptor.preSend(abonnement, canal)).isSameAs(abonnement);
        assertThat(verificationsVideo)
            .containsExactly(new CheckSessionVideoAccessUseCase.Query(SESSION_VIDEO, PARTICIPANT));
        assertThat(verifications).isEmpty();
        assertThat(verificationsSuivi).isEmpty();
    }

    @Test
    @DisplayName("consultation video : un tiers refuse par le use case ne s'abonne pas")
    void consultationVideoRefusee() {
        assertThatThrownBy(() -> interceptor.preSend(
            trame(StompCommand.SUBSCRIBE, DestinationVideo.de(SESSION_VIDEO), TIERS), canal))
            .isInstanceOf(AccesSessionVideoRefuseException.class);
        assertThat(verificationsVideo)
            .containsExactly(new CheckSessionVideoAccessUseCase.Query(SESSION_VIDEO, TIERS));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/topic/video/eeeeeeee-0000-0000-0000-00000000000e",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000e.extra",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000e/",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000e\n",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000e ",
        " /topic/video.eeeeeeee-0000-0000-0000-00000000000e",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000e,/topic/video.ffffffff-0000-0000-0000-00000000000f",
        "/topic/video.EEEEEEEE-0000-0000-0000-00000000000E",
        "/topic/video.eeeeeeee00000000000000000000000e",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000",
        "/topic/video.",
        "/topic/video",
        "/topic/videoXeeeeeeee-0000-0000-0000-00000000000e",
        "/topic/video.*",
        "/topic/video.**",
        "/topic/video.{sessionId}",
        "/topic/video.?eeeeeee-0000-0000-0000-00000000000e",
        "/queue/video.eeeeeeee-0000-0000-0000-00000000000e",
        "/user/topic/video.eeeeeeee-0000-0000-0000-00000000000e",
        "/app/video.eeeeeeee-0000-0000-0000-00000000000e",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000e/../conversation.cccccccc-0000-0000-0000-000000000003",
    })
    @DisplayName("consultation video : seule la forme exacte /topic/video.{uuid minuscule} est reconnue")
    void varianteDeLaConsultationVideoRefusee(String destination) {
        assertRefuseeSansConsultation(destination);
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
        "/topic/**",
        "/topic/*",
        "/**",
    })
    @DisplayName("toute autre destination d'abonnement est refusée, sans consulter les conversations ni le suivi")
    void destinationInconnueRefusee(String destination) {
        assertRefuseeSansConsultation(destination);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        // Forme de l'issue #11, avec une barre : la destination retenue est /topic/tracking.{uuid}, comme le chat.
        "/topic/tracking/dddddddd-0000-0000-0000-00000000000d",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000d.extra",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000d/",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000d\n",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000d ",
        " /topic/tracking.dddddddd-0000-0000-0000-00000000000d",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000d,/topic/tracking.eeeeeeee-0000-0000-0000-00000000000e",
        "/topic/tracking.DDDDDDDD-0000-0000-0000-00000000000D",
        "/topic/tracking.dddddddd00000000000000000000000d",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000",
        "/topic/tracking.",
        "/topic/tracking",
        "/topic/trackingXdddddddd-0000-0000-0000-00000000000d",
        "/topic/tracking.*",
        "/topic/tracking.**",
        "/topic/tracking.{demandeId}",
        "/topic/tracking.?ddddddd-0000-0000-0000-00000000000d",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000?",
        "/queue/tracking.dddddddd-0000-0000-0000-00000000000d",
        "/user/topic/tracking.dddddddd-0000-0000-0000-00000000000d",
        "/app/tracking.dddddddd-0000-0000-0000-00000000000d",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000d/../conversation.cccccccc-0000-0000-0000-000000000003",
    })
    @DisplayName("suivi GPS : seule la forme exacte /topic/tracking.{uuid minuscule} est reconnue ; toute variante est refusée")
    void varianteDuSuiviRefusee(String destination) {
        assertRefuseeSansConsultation(destination);
    }

    @Test
    @DisplayName("abonnement sans destination : refusé")
    void sansDestination() {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.SUBSCRIBE, null, PARTICIPANT), canal))
            .isInstanceOf(AccessDeniedException.class);
        assertThat(verifications).isEmpty();
        assertThat(verificationsSuivi).isEmpty();
        assertThat(verificationsVideo).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/topic/conversation.cccccccc-0000-0000-0000-000000000003",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000d",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000e"})
    @DisplayName("abonnement d'une session non authentifiée : refusé, sans consultation")
    void sansUtilisateur(String destination) {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.SUBSCRIBE, destination, null), canal))
            .isInstanceOf(AccessDeniedException.class);
        assertThat(verifications).isEmpty();
        assertThat(verificationsSuivi).isEmpty();
        assertThat(verificationsVideo).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/topic/conversation.cccccccc-0000-0000-0000-000000000003",
        "/topic/tracking.dddddddd-0000-0000-0000-00000000000d",
        "/topic/video.eeeeeeee-0000-0000-0000-00000000000e", "/app/chat", "/app/tracking", "/queue/x"})
    @DisplayName("aucun SEND client n'est accepté, même vers sa propre conversation ou son propre suivi (injection via le broker)")
    void sendRefuse(String destination) {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.SEND, destination, PARTICIPANT), canal))
            .isInstanceOf(AccessDeniedException.class);
        assertThat(verifications).isEmpty();
        assertThat(verificationsSuivi).isEmpty();
        assertThat(verificationsVideo).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = {"CONNECT", "STOMP", "DISCONNECT", "UNSUBSCRIBE", "ACK", "NACK"})
    @DisplayName("les trames de gestion de session passent sans contrôle de conversation ni de suivi")
    void tramesDeSession(StompCommand commande) {
        Message<byte[]> trame = trame(commande, null, PARTICIPANT);

        assertThat(interceptor.preSend(trame, canal)).isSameAs(trame);
        assertThat(verifications).isEmpty();
        assertThat(verificationsSuivi).isEmpty();
        assertThat(verificationsVideo).isEmpty();
    }

    private void assertRefuseeSansConsultation(String destination) {
        assertThatThrownBy(() -> interceptor.preSend(trame(StompCommand.SUBSCRIBE, destination, PARTICIPANT), canal))
            .isInstanceOf(AccessDeniedException.class)
            .hasMessage("Destination d'abonnement non autorisée");
        assertThat(verifications).isEmpty();
        assertThat(verificationsSuivi).isEmpty();
        assertThat(verificationsVideo).isEmpty();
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
