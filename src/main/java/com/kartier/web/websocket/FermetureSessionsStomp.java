package com.kartier.web.websocket;

import com.kartier.application.port.out.FermerSessionsTempsReelPort;
import com.kartier.domain.exception.RefusMetierException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

/**
 * Ferme les sessions STOMP d'un utilisateur dont les jetons viennent d'être révoqués (#29), <b>après la validation</b> de
 * la transaction du use case : une reconnexion immédiate relit l'état validé et est refusée ; une désactivation annulée ne
 * ferme rien.
 *
 * <p>Chaque session reçoit une trame ERROR qui porte le motif (message et en-tête {@value ErreursStomp#ENTETE_CODE}) ; Spring
 * ferme la session après une trame ERROR, et le broker oublie ses abonnements. Les sessions sont celles que connaît le
 * registre de cette instance ({@link SimpUserRegistry}) : avec le broker simple, c'est le cas de toutes (ADR 0010).
 */
@Component
public class FermetureSessionsStomp implements FermerSessionsTempsReelPort {

    private static final Logger LOG = LoggerFactory.getLogger(FermetureSessionsStomp.class);

    private final SimpUserRegistry utilisateursConnectes;
    private final MessageChannel versLesClients;

    public FermetureSessionsStomp(SimpUserRegistry utilisateursConnectes,
                                  @Qualifier("clientOutboundChannel") MessageChannel versLesClients) {
        this.utilisateursConnectes = utilisateursConnectes;
        this.versLesClients = versLesClients;
    }

    @Override
    public void fermerSessions(UUID utilisateurId, RefusMetierException motif) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()
            || !TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Fermeture des sessions temps réel : la transaction du use case appelant est exigée");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                fermer(utilisateurId, motif);
            }
        });
    }

    private void fermer(UUID utilisateurId, RefusMetierException motif) {
        SimpUser utilisateur = utilisateursConnectes.getUser(utilisateurId.toString());
        if (utilisateur == null) {
            return;
        }
        for (SimpSession session : utilisateur.getSessions()) {
            try {
                versLesClients.send(erreur(session.getId(), motif));
            } catch (MessagingException echec) {
                LOG.warn("Session STOMP {} de l'utilisateur {} non fermée après la révocation de ses jetons : {}",
                    session.getId(), utilisateurId, echec.getMessage());
            }
        }
    }

    private static Message<byte[]> erreur(String sessionId, RefusMetierException motif) {
        StompHeaderAccessor entetes = StompHeaderAccessor.create(StompCommand.ERROR);
        entetes.setMessage(motif.getMessage());
        entetes.setNativeHeader(ErreursStomp.ENTETE_CODE, motif.getCode().name());
        entetes.setSessionId(sessionId);
        return MessageBuilder.createMessage(new byte[0], entetes.getMessageHeaders());
    }
}
