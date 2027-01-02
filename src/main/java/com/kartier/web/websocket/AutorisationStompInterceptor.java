package com.kartier.web.websocket;

import com.kartier.application.port.in.CheckConversationAccessUseCase;
import com.kartier.application.port.in.CheckSessionVideoAccessUseCase;
import com.kartier.application.port.in.CheckSuiviAccessUseCase;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Autorise les trames STOMP entrantes, après {@code AuthentificationStompInterceptor} (#22) :
 * <ul>
 *   <li>SUBSCRIBE : liste blanche, chaque destination avec son contrôle d'accès ; toute autre destination est
 *       refusée :
 *       <ul>
 *         <li>{@code /topic/conversation.{uuid}} : un participant de la conversation (#22) ;</li>
 *         <li>{@code /topic/tracking.{uuid}} : le client de la demande, pour suivre la position du prestataire
 *             ({@link DestinationSuivi}, #11) ;</li>
 *         <li>{@code /topic/video.{uuid}} : les deux participants d'une consultation vidéo, pour en recevoir les
 *             signaux de négociation et les changements d'état ({@link DestinationVideo}, #40) ;</li>
 *       </ul></li>
 *   <li>SEND : toujours refusé. Aucun {@code @MessageMapping} n'existe, et un SEND vers {@code /topic/…}
 *       serait diffusé tel quel par le broker à tous les abonnés, sans passer par l'API REST.</li>
 * </ul>
 * Un refus lève une exception : Spring répond par une trame ERROR et ferme la session STOMP.
 */
@Component
public class AutorisationStompInterceptor implements ChannelInterceptor {

    private static final Pattern TOPIC_CONVERSATION = Pattern.compile(
        "^/topic/conversation\\.([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})$");

    private final CheckConversationAccessUseCase checkConversationAccess;
    private final CheckSuiviAccessUseCase checkSuiviAccess;
    private final CheckSessionVideoAccessUseCase checkSessionVideoAccess;

    public AutorisationStompInterceptor(CheckConversationAccessUseCase checkConversationAccess,
                                        CheckSuiviAccessUseCase checkSuiviAccess,
                                        CheckSessionVideoAccessUseCase checkSessionVideoAccess) {
        this.checkConversationAccess = checkConversationAccess;
        this.checkSuiviAccess = checkSuiviAccess;
        this.checkSessionVideoAccess = checkSessionVideoAccess;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor entetes = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (entetes == null || entetes.getCommand() == null) {
            return message;
        }
        switch (entetes.getCommand()) {
            case SEND -> throw new AccessDeniedException("Les messages s'envoient par l'API REST");
            case SUBSCRIBE -> autoriserAbonnement(entetes);
            default -> {
                // CONNECT, DISCONNECT, UNSUBSCRIBE, ACK, NACK : gestion de session, rien à autoriser ici.
            }
        }
        return message;
    }

    private void autoriserAbonnement(StompHeaderAccessor entetes) {
        Principal utilisateur = entetes.getUser();
        if (utilisateur == null) {
            throw new AccessDeniedException("Session STOMP non authentifiée");
        }
        String destination = entetes.getDestination();
        Matcher conversation = destination == null ? null : TOPIC_CONVERSATION.matcher(destination);
        if (conversation != null && conversation.matches()) {
            checkConversationAccess.execute(new CheckConversationAccessUseCase.Query(
                UUID.fromString(conversation.group(1)), UUID.fromString(utilisateur.getName())));
            return;
        }
        Optional<UUID> demandeSuivie = DestinationSuivi.demandeSuivie(destination);
        if (demandeSuivie.isPresent()) {
            checkSuiviAccess.execute(new CheckSuiviAccessUseCase.Query(
                demandeSuivie.get(), UUID.fromString(utilisateur.getName())));
            return;
        }
        Optional<UUID> sessionVideo = DestinationVideo.sessionEcoutee(destination);
        if (sessionVideo.isPresent()) {
            checkSessionVideoAccess.execute(new CheckSessionVideoAccessUseCase.Query(
                sessionVideo.get(), UUID.fromString(utilisateur.getName())));
            return;
        }
        throw new AccessDeniedException("Destination d'abonnement non autorisée");
    }
}
