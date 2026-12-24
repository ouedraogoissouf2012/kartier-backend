package com.kartier.infrastructure.security;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Authentifie la session STOMP par le JWT de l'en-tête natif {@code Authorization: Bearer …} du CONNECT
 * (#22). L'utilisateur ainsi établi est celui que voient toutes les trames suivantes de la session.
 * Un CONNECT sans jeton valide est refusé : Spring renvoie une trame ERROR et ferme la session.
 */
@Component
@RequiredArgsConstructor
public class AuthentificationStompInterceptor implements ChannelInterceptor {

    private static final String PREFIXE = "Bearer ";

    private final JwtAdapter jwtAdapter;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor entetes = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (entetes == null || !estUneConnexion(entetes.getCommand())) {
            return message;
        }
        String authorization = entetes.getFirstNativeHeader("Authorization");
        if (authorization == null || !authorization.startsWith(PREFIXE)) {
            throw new AccessDeniedException("Jeton d'authentification manquant");
        }
        String jeton = authorization.substring(PREFIXE.length());
        if (!jwtAdapter.isTokenValid(jeton)) {
            throw new AccessDeniedException("Jeton d'authentification invalide ou expiré");
        }
        entetes.setUser(new UsernamePasswordAuthenticationToken(jwtAdapter.extractUserId(jeton), null, List.of()));
        return message;
    }

    /** STOMP 1.2 : la trame {@code STOMP} est un alias de {@code CONNECT}, elle doit être contrôlée pareil. */
    private static boolean estUneConnexion(StompCommand commande) {
        return commande == StompCommand.CONNECT || commande == StompCommand.STOMP;
    }
}
