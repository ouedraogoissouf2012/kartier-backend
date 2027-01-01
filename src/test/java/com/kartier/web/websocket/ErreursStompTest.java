package com.kartier.web.websocket;

import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;

import static org.assertj.core.api.Assertions.assertThat;

/** Trames ERROR STOMP : un refus du domaine y porte son message et son code (#29), comme une erreur HTTP (ADR 0009). */
class ErreursStompTest {

    private final ErreursStomp erreurs = new ErreursStomp();

    @Test
    @DisplayName("refus du domaine enveloppé par Spring : message présentable et code du refus, pas le texte de l'enveloppe")
    void refusDuDomaine() {
        StompHeaderAccessor trame = erreur(null, new MessageDeliveryException(
            MessageBuilder.withPayload(new byte[0]).build(), "Failed to send message", new CompteDesactiveException()));

        assertThat(trame.getCommand()).isEqualTo(StompCommand.ERROR);
        assertThat(trame.getMessage()).isEqualTo("Compte désactivé");
        assertThat(trame.getFirstNativeHeader(ErreursStomp.ENTETE_CODE)).isEqualTo("COMPTE_DESACTIVE");
    }

    @Test
    @DisplayName("jeton révoqué, abonnement refusé par un use case : leur propre message et leur code")
    void autresRefus() {
        assertThat(erreur(null, new SessionRevoqueeException()).getFirstNativeHeader(ErreursStomp.ENTETE_CODE))
            .isEqualTo("SESSION_REVOQUEE");
        StompHeaderAccessor abonnement = erreur(null, new MessageDeliveryException(
            MessageBuilder.withPayload(new byte[0]).build(), "Failed to send message", new AccesConversationRefuseException()));
        assertThat(abonnement.getMessage()).isEqualTo("Conversation inaccessible");
        assertThat(abonnement.getFirstNativeHeader(ErreursStomp.ENTETE_CODE)).isEqualTo("ACCES_REFUSE");
    }

    @Test
    @DisplayName("autre erreur : traitement de Spring inchangé (message de l'exception, aucun code)")
    void autreErreur() {
        StompHeaderAccessor trame = erreur(null, new AccessDeniedException("Jeton d'authentification manquant"));

        assertThat(trame.getMessage()).isEqualTo("Jeton d'authentification manquant");
        assertThat(trame.getFirstNativeHeader(ErreursStomp.ENTETE_CODE)).isNull();
    }

    @Test
    @DisplayName("l'accusé de réception demandé par la trame refusée est conservé (comportement de Spring)")
    void accuseDeReception() {
        StompHeaderAccessor abonnement = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        abonnement.setReceipt("recu-1");
        Message<byte[]> trameDuClient = MessageBuilder.createMessage(new byte[0], abonnement.getMessageHeaders());

        assertThat(erreur(trameDuClient, new CompteDesactiveException()).getReceiptId()).isEqualTo("recu-1");
    }

    private StompHeaderAccessor erreur(Message<byte[]> trameDuClient, Throwable cause) {
        Message<byte[]> erreur = erreurs.handleClientMessageProcessingError(trameDuClient, cause);
        assertThat(erreur).isNotNull();
        return StompHeaderAccessor.wrap(erreur);
    }
}
