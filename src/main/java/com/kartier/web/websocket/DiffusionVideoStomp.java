package com.kartier.web.websocket;

import com.kartier.application.port.out.DiffusionVideoPort;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.SignalVideo;
import com.kartier.web.dto.response.SessionVideoResponse;
import com.kartier.web.dto.response.SignalVideoMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

/**
 * Diffuse signaux et changements d'état au broker STOMP, sur {@link DestinationVideo#de}, <b>après la validation</b>
 * de la transaction du use case (#40) : une transition annulée n'est jamais annoncée, et un signal dont le contrôle
 * d'accès a échoué n'est jamais relayé. Seuls les deux participants de la session peuvent être abonnés à cette
 * destination (liste blanche de {@link AutorisationStompInterceptor}).
 *
 * <p>Un échec du broker après validation est journalisé <b>sans le contenu du signal</b> — SDP et candidats ICE
 * portent les adresses IP des deux appareils — et n'est pas propagé : l'état de la session est enregistré, les
 * participants le retrouvent par {@code GET}. Un signal perdu est en revanche définitif : la négociation WebRTC
 * n'étant pas conservée, c'est au client de reprendre l'appel.
 */
@Component
public class DiffusionVideoStomp implements DiffusionVideoPort {

    private static final Logger LOG = LoggerFactory.getLogger(DiffusionVideoStomp.class);

    private final SimpMessageSendingOperations messagerie;

    public DiffusionVideoStomp(SimpMessageSendingOperations messagerie) {
        this.messagerie = messagerie;
    }

    @Override
    public void diffuserSignal(SessionVideo session, UUID emetteurId, SignalVideo signal) {
        UUID sessionId = session.getId();
        apresValidation(() -> envoyer(sessionId, SignalVideoMessage.de(sessionId, emetteurId, signal),
            "signal " + signal.type().name()));
    }

    @Override
    public void diffuserEtat(SessionVideo session) {
        apresValidation(() -> envoyer(session.getId(), SessionVideoResponse.de(session),
            "état " + session.getStatut().name()));
    }

    private static void apresValidation(Runnable envoi) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()
            || !TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                "Diffusion d'une consultation vidéo : la transaction du use case appelant est exigée");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                envoi.run();
            }
        });
    }

    private void envoyer(UUID sessionId, Object message, String quoi) {
        try {
            messagerie.convertAndSend(DestinationVideo.de(sessionId), message);
        } catch (MessagingException echec) {
            LOG.warn("Consultation {} : {} non diffusé : {}", sessionId, quoi, echec.getMessage());
        }
    }
}
