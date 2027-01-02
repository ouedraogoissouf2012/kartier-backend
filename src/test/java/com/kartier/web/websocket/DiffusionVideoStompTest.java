package com.kartier.web.websocket;

import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.SignalVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import com.kartier.domain.model.video.TypeSignal;
import com.kartier.web.dto.response.SessionVideoResponse;
import com.kartier.web.dto.response.SignalVideoMessage;
import com.kartier.web.websocket.DiffusionPositionStompTest.TransactionsSansRessource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Diffusion STOMP d'une consultation vidéo (#40) : vers {@code /topic/video.{sessionId}} exactement, et <b>après la
 * validation</b> de la transaction du use case. Un signal dont le contrôle d'accès échoue, ou une transition annulée,
 * ne sont jamais diffusés.
 */
class DiffusionVideoStompTest {

    private static final UUID SESSION = UUID.fromString("0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6");
    private static final UUID DEMANDE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CLIENT = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID PRESTATAIRE = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0);
    private static final String DESTINATION = "/topic/video.0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6";
    private static final SignalVideo OFFRE = new SignalVideo(TypeSignal.OFFRE, "v=0\r\no=- 42 2 IN IP4 127.0.0.1\r\n");

    private SimpMessageSendingOperations messagerie;
    private DiffusionVideoStomp diffusion;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        messagerie = mock(SimpMessageSendingOperations.class);
        diffusion = new DiffusionVideoStomp(messagerie);
        transaction = new TransactionTemplate(new TransactionsSansRessource());
    }

    private static SessionVideo session() {
        return SessionVideo.proposer(DEMANDE, CLIENT, PRESTATAIRE, T0).toBuilder().id(SESSION).build();
    }

    @Test
    @DisplayName("transaction validée : le signal part sur la destination de la session, après la validation seulement")
    void signalDiffuseApresValidation() {
        transaction.executeWithoutResult(statut -> {
            diffusion.diffuserSignal(session(), CLIENT, OFFRE);
            verifyNoInteractions(messagerie);
        });

        verify(messagerie).convertAndSend(DESTINATION, SignalVideoMessage.de(SESSION, CLIENT, OFFRE));
    }

    @Test
    @DisplayName("transaction annulée : aucun signal n'est relayé")
    void signalNonDiffuseSiAnnulation() {
        transaction.executeWithoutResult(statut -> {
            diffusion.diffuserSignal(session(), CLIENT, OFFRE);
            statut.setRollbackOnly();
        });

        verifyNoInteractions(messagerie);
    }

    @Test
    @DisplayName("transaction validée : le nouvel état est annoncé sur la même destination")
    void etatDiffuseApresValidation() {
        SessionVideo enCours = session().rejoindre(PRESTATAIRE, T0.plusSeconds(20));

        transaction.executeWithoutResult(statut -> {
            diffusion.diffuserEtat(enCours);
            verifyNoInteractions(messagerie);
        });

        verify(messagerie).convertAndSend(DESTINATION, SessionVideoResponse.de(enCours));
    }

    @Test
    @DisplayName("transaction annulée : aucune transition n'est annoncée")
    void etatNonDiffuseSiAnnulation() {
        transaction.executeWithoutResult(statut -> {
            diffusion.diffuserEtat(session().refuser(PRESTATAIRE, T0.plusSeconds(10)));
            statut.setRollbackOnly();
        });

        verifyNoInteractions(messagerie);
    }

    /**
     * Hors transaction, la diffusion n'aurait aucun moment où s'accrocher et partirait avant l'écriture. L'échec est
     * immédiat et bruyant, plutôt qu'une diffusion silencieusement prématurée.
     */
    @Test
    @DisplayName("hors transaction : les deux diffusions échouent immédiatement")
    void horsTransaction() {
        assertThatThrownBy(() -> diffusion.diffuserSignal(session(), CLIENT, OFFRE))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> diffusion.diffuserEtat(session()))
            .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(messagerie);
    }

    /**
     * L'état est enregistré : les participants le retrouvent par {@code GET}, donc un broker en panne ne doit pas
     * annuler la transaction après coup. Le signal, lui, est définitivement perdu — il n'est conservé nulle part, et
     * c'est au client de reprendre l'appel.
     */
    @Test
    @DisplayName("un échec du broker après validation n'est pas propagé")
    void echecDuBrokerNonPropage() {
        doThrow(new MessageDeliveryException("broker indisponible")).when(messagerie)
            .convertAndSend(anyString(), any(Object.class));

        assertThatCode(() -> transaction.executeWithoutResult(statut -> {
            diffusion.diffuserSignal(session(), CLIENT, OFFRE);
            diffusion.diffuserEtat(session().toBuilder().statut(StatutSessionVideo.TERMINEE)
                .closeLe(T0.plusMinutes(1)).build());
        })).doesNotThrowAnyException();
    }
}
