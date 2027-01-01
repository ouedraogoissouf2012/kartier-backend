package com.kartier.bootstrap.config;

import com.kartier.infrastructure.security.AuthentificationStompInterceptor;
import com.kartier.web.websocket.AutorisationStompInterceptor;
import com.kartier.web.websocket.ErreursStomp;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import java.util.List;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final AuthentificationStompInterceptor authentification;
    private final AutorisationStompInterceptor autorisation;
    private final String[] originesAutorisees;

    /** Origines de la poignée de main : celles du CORS de l'API, une seule liste validée au démarrage (#34). */
    public WebSocketConfig(AuthentificationStompInterceptor authentification,
                           AutorisationStompInterceptor autorisation,
                           OriginesNavigateur origines) {
        this.authentification = authentification;
        this.autorisation = autorisation;
        this.originesAutorisees = origines.originesAutorisees().toArray(String[]::new);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // Prefix pour les topics auxquels les clients s'abonnent
        registry.enableSimpleBroker("/topic", "/queue");
        // Prefix pour les messages envoyés au serveur
        registry.setApplicationDestinationPrefixes("/app");
        // Prefix pour les messages point-à-point
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
            .setAllowedOrigins(originesAutorisees)
            .withSockJS();  // Fallback pour les navigateurs sans WS natif
        // #29 : une trame refusée reçoit une trame ERROR avec le message et le code du refus (« Compte désactivé »…).
        registry.setErrorHandler(new ErreursStomp());
    }

    /** Authentification du CONNECT d'abord, puis autorisation des SUBSCRIBE / SEND (#22). L'ordre compte. */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(intercepteursEntrants().toArray(ChannelInterceptor[]::new));
    }

    List<ChannelInterceptor> intercepteursEntrants() {
        return List.of(authentification, autorisation);
    }
}
