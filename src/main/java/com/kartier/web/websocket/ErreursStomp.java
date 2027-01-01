package com.kartier.web.websocket;

import com.kartier.domain.exception.RefusMetierException;
import org.springframework.lang.Nullable;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

/**
 * Trames ERROR envoyées au client STOMP dont une trame est refusée (#29). Un refus du domaine ({@link RefusMetierException},
 * ADR 0009) y porte son message présentable et son code stable (en-tête {@value #ENTETE_CODE}), comme le corps d'une erreur
 * HTTP : un compte désactivé reçoit « Compte désactivé » et {@code COMPTE_DESACTIVE}. Sans cela, Spring n'envoyait que le
 * message de l'enveloppe de l'exception (« Failed to send message to … »). Toute autre erreur garde le traitement de Spring.
 * Après la trame ERROR, Spring ferme la session.
 */
public class ErreursStomp extends StompSubProtocolErrorHandler {

    /** En-tête de la trame ERROR qui porte le code du refus ({@code CodeRefus}). */
    public static final String ENTETE_CODE = "code";

    @Override
    protected Message<byte[]> handleInternal(StompHeaderAccessor erreur, byte[] corps, @Nullable Throwable cause,
                                             @Nullable StompHeaderAccessor trameDuClient) {
        RefusMetierException refus = refus(cause);
        if (refus != null) {
            erreur.setMessage(refus.getMessage());
            erreur.setNativeHeader(ENTETE_CODE, refus.getCode().name());
        }
        return super.handleInternal(erreur, corps, cause, trameDuClient);
    }

    /** Le refus du domaine à l'origine de l'erreur : Spring l'enveloppe dans une {@code MessageDeliveryException}. */
    private static RefusMetierException refus(@Nullable Throwable erreur) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            if (cause instanceof RefusMetierException refus) {
                return refus;
            }
        }
        return null;
    }
}
