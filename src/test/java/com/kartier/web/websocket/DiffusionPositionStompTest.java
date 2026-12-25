package com.kartier.web.websocket;

import com.kartier.domain.model.PositionSuivi;
import com.kartier.domain.vo.GeoLocation;
import com.kartier.web.dto.response.PositionSuiviResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Diffusion STOMP d'une position (#11) : vers {@code /topic/tracking.{demandeId}} exactement, avec les seuls champs du
 * contrat, et <b>après la validation</b> de la transaction du use case. Une position dont l'enregistrement est
 * annulé n'est jamais diffusée.
 */
class DiffusionPositionStompTest {

    private static final UUID DEMANDE = UUID.fromString("0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6");
    private static final PositionSuivi POSITION =
        new PositionSuivi(DEMANDE, new GeoLocation(5.3364, -4.0267), LocalDateTime.of(2026, 12, 25, 9, 30, 15, 123_456_000));

    private SimpMessageSendingOperations messagerie;
    private DiffusionPositionStomp diffusion;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        messagerie = mock(SimpMessageSendingOperations.class);
        diffusion = new DiffusionPositionStomp(messagerie);
        transaction = new TransactionTemplate(new TransactionsSansRessource());
    }

    @Test
    @DisplayName("transaction validée : la position est diffusée sur le topic de sa demande, après la validation seulement")
    void diffuseeApresValidation() {
        transaction.executeWithoutResult(statut -> {
            diffusion.diffuser(POSITION);
            verifyNoInteractions(messagerie);
        });

        verify(messagerie).convertAndSend("/topic/tracking.0f5e8a9c-1b2d-4c3e-8f70-a1b2c3d4e5f6",
            new PositionSuiviResponse(DEMANDE, 5.3364, -4.0267, LocalDateTime.of(2026, 12, 25, 9, 30, 15, 123_456_000)));
    }

    @Test
    @DisplayName("transaction annulée : rien n'est diffusé")
    void annulee() {
        transaction.executeWithoutResult(statut -> {
            diffusion.diffuser(POSITION);
            statut.setRollbackOnly();
        });

        verifyNoInteractions(messagerie);
    }

    @Test
    @DisplayName("transaction interrompue par une exception : rien n'est diffusé")
    void enEchec() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(statut -> {
            diffusion.diffuser(POSITION);
            throw new IllegalStateException("échec après la demande de diffusion");
        })).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(messagerie);
    }

    @Test
    @DisplayName("hors transaction : erreur de programmation, rien n'est diffusé (on ne diffuse pas une position non enregistrée)")
    void horsTransaction() {
        assertThatThrownBy(() -> diffusion.diffuser(POSITION)).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(messagerie);
    }

    @Test
    @DisplayName("échec du broker après validation : la position reste enregistrée, l'erreur n'est pas propagée à l'appelant")
    void echecDuBroker() {
        doThrow(new MessageDeliveryException("broker arrêté")).when(messagerie).convertAndSend(anyString(), any(Object.class));

        assertThatCode(() -> transaction.executeWithoutResult(statut -> diffusion.diffuser(POSITION)))
            .doesNotThrowAnyException();
        verify(messagerie).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    @DisplayName("le message ne contient que demandeId, latitude, longitude et recueLe")
    void champsDuMessage() {
        assertThat(PositionSuiviResponse.class.getRecordComponents())
            .extracting(composant -> composant.getName())
            .containsExactly("demandeId", "latitude", "longitude", "recueLe");
        assertThat(PositionSuiviResponse.de(POSITION))
            .isEqualTo(new PositionSuiviResponse(DEMANDE, 5.3364, -4.0267, POSITION.recueLe()));
    }

    /** Gestionnaire de transactions sans ressource : seule la synchronisation (validation, annulation) est réelle. */
    static final class TransactionsSansRessource extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
