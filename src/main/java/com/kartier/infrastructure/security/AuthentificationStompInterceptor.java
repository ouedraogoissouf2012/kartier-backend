package com.kartier.infrastructure.security;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Authentifie la session STOMP par le JWT de l'en-tête natif {@code Authorization: Bearer …} du CONNECT (#22), puis la
 * revérifie à chaque trame qui agit, SUBSCRIBE et SEND (#29) : l'état du compte est relu en base, et la session d'un compte
 * désactivé depuis le CONNECT, ou dont les jetons ont été révoqués, ne s'abonne plus à rien.
 *
 * <p>Un CONNECT sans jeton authentique, ou dont le compte refuse la session, est refusé ; un SUBSCRIBE ou un SEND d'une
 * session révoquée aussi. Spring répond par une trame ERROR (motif et code : {@code ErreursStomp}) et ferme la session.
 * DISCONNECT, UNSUBSCRIBE, ACK et NACK ne sont pas revérifiés : ils n'ouvrent l'accès à rien.
 */
@Component
public class AuthentificationStompInterceptor implements ChannelInterceptor {

    private static final String PREFIXE = "Bearer ";

    private final AuthentificationParJeton authentification;

    public AuthentificationStompInterceptor(AuthentificationParJeton authentification) {
        this.authentification = authentification;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor entetes = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (entetes == null || entetes.getCommand() == null) {
            return message;
        }
        switch (entetes.getCommand()) {
            // STOMP 1.2 : la trame STOMP est un alias de CONNECT, elle doit être contrôlée pareil.
            case CONNECT, STOMP -> authentifierConnexion(entetes);
            case SUBSCRIBE, SEND -> reverifierSession(entetes);
            default -> {
                // DISCONNECT, UNSUBSCRIBE, ACK, NACK : rien à revérifier.
            }
        }
        return message;
    }

    private void authentifierConnexion(StompHeaderAccessor entetes) {
        String authorization = entetes.getFirstNativeHeader("Authorization");
        if (authorization == null || !authorization.startsWith(PREFIXE)) {
            throw new AccessDeniedException("Jeton d'authentification manquant");
        }
        Authentication authentifie = authentification.authentifier(authorization.substring(PREFIXE.length()))
            .orElseThrow(() -> new AccessDeniedException("Jeton d'authentification invalide ou expiré"));
        entetes.setUser(authentifie);
    }

    /**
     * La session établie au CONNECT porte les revendications de son jeton. Sans elles (session non authentifiée),
     * {@code AutorisationStompInterceptor} refuse l'abonnement ; un SEND est refusé dans tous les cas.
     */
    private void reverifierSession(StompHeaderAccessor entetes) {
        if (entetes.getUser() instanceof Authentication session
            && session.getPrincipal() instanceof RevendicationsJeton revendications) {
            authentification.reverifier(revendications);
        }
    }
}
