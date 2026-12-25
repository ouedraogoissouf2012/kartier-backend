package com.kartier.web.websocket;

import com.kartier.application.port.out.DiffuserPositionPort;
import com.kartier.domain.model.PositionSuivi;
import com.kartier.web.dto.response.PositionSuiviResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Diffuse une position au broker STOMP, sur {@link DestinationSuivi#de}, <b>après la validation</b> de la transaction
 * du use case (#11) : une position dont l'enregistrement est annulé n'est jamais diffusée. Seul le client de la
 * demande peut être abonné à cette destination (liste blanche de {@link AutorisationStompInterceptor}).
 *
 * <p>Le message est le même que la réponse HTTP ({@link PositionSuiviResponse}) : identifiant de la demande,
 * coordonnées, instant de réception. Un échec du broker après validation est journalisé sans les coordonnées et
 * n'est pas propagé : la position est enregistrée, le client la retrouve par {@code GET}.
 */
@Component
public class DiffusionPositionStomp implements DiffuserPositionPort {

    private static final Logger LOG = LoggerFactory.getLogger(DiffusionPositionStomp.class);

    private final SimpMessageSendingOperations messagerie;

    public DiffusionPositionStomp(SimpMessageSendingOperations messagerie) {
        this.messagerie = messagerie;
    }

    @Override
    public void diffuser(PositionSuivi position) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()
            || !TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Diffusion d'une position : la transaction du use case appelant est exigée");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                envoyer(position);
            }
        });
    }

    private void envoyer(PositionSuivi position) {
        try {
            messagerie.convertAndSend(DestinationSuivi.de(position.demandeId()), PositionSuiviResponse.de(position));
        } catch (MessagingException echec) {
            LOG.warn("Position de la demande {} enregistrée mais non diffusée : {}", position.demandeId(), echec.getMessage());
        }
    }
}
