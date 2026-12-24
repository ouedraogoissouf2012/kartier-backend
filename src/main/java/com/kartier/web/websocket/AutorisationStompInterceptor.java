package com.kartier.web.websocket;

import com.kartier.application.port.in.CheckConversationAccessUseCase;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Autorise les trames STOMP entrantes, après {@code AuthentificationStompInterceptor} (#22) :
 * <ul>
 *   <li>SUBSCRIBE : uniquement {@code /topic/conversation.{uuid}}, et seulement pour un participant ;
 *       toute autre destination est refusée (liste blanche) ;</li>
 *   <li>SEND : toujours refusé. Aucun {@code @MessageMapping} n'existe, et un SEND vers {@code /topic/…}
 *       serait diffusé tel quel par le broker à tous les abonnés, sans passer par l'API REST.</li>
 * </ul>
 */
@Component
public class AutorisationStompInterceptor implements ChannelInterceptor {

    private static final Pattern TOPIC_CONVERSATION = Pattern.compile(
        "^/topic/conversation\\.([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})$");

    private final CheckConversationAccessUseCase checkConversationAccess;

    public AutorisationStompInterceptor(CheckConversationAccessUseCase checkConversationAccess) {
        this.checkConversationAccess = checkConversationAccess;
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
        Matcher topic = destination == null ? null : TOPIC_CONVERSATION.matcher(destination);
        if (topic == null || !topic.matches()) {
            throw new AccessDeniedException("Destination d'abonnement non autorisée");
        }
        checkConversationAccess.execute(new CheckConversationAccessUseCase.Query(
            UUID.fromString(topic.group(1)), UUID.fromString(utilisateur.getName())));
    }
}
