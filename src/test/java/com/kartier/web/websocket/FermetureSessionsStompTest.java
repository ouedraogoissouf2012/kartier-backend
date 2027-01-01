package com.kartier.web.websocket;

import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Fermeture des sessions STOMP d'un utilisateur dont les jetons sont révoqués (#29) : une trame ERROR typée par session,
 * adressée à cette session, <b>après la validation</b> de la transaction du use case ; rien si elle est annulée.
 */
class FermetureSessionsStompTest {

    private static final UUID UTILISATEUR = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000029");

    private SimpUserRegistry registre;
    private MessageChannel versLesClients;
    private FermetureSessionsStomp fermeture;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        registre = mock(SimpUserRegistry.class);
        versLesClients = mock(MessageChannel.class);
        when(versLesClients.send(any())).thenReturn(true);
        fermeture = new FermetureSessionsStomp(registre, versLesClients);
        transaction = new TransactionTemplate(new DiffusionPositionStompTest.TransactionsSansRessource());
    }

    @Test
    @DisplayName("transaction validée : chaque session de l'utilisateur reçoit une trame ERROR (message, code), après la validation")
    void sessionsFermeesApresValidation() {
        connecte(UTILISATEUR, "session-1", "session-2");

        transaction.executeWithoutResult(statut -> {
            fermeture.fermerSessions(UTILISATEUR, new CompteDesactiveException());
            verifyNoInteractions(versLesClients, registre);
        });

        List<StompHeaderAccessor> trames = tramesEnvoyees(2);
        assertThat(trames).extracting(StompHeaderAccessor::getSessionId).containsExactlyInAnyOrder("session-1", "session-2");
        assertThat(trames).allSatisfy(trame -> {
            assertThat(trame.getCommand()).isEqualTo(StompCommand.ERROR);
            assertThat(trame.getMessage()).isEqualTo("Compte désactivé");
            assertThat(trame.getFirstNativeHeader(ErreursStomp.ENTETE_CODE)).isEqualTo("COMPTE_DESACTIVE");
        });
    }

    @Test
    @DisplayName("le motif est celui reçu : SESSION_REVOQUEE après une réactivation")
    void motifTransmis() {
        connecte(UTILISATEUR, "session-1");

        transaction.executeWithoutResult(statut -> fermeture.fermerSessions(UTILISATEUR, new SessionRevoqueeException()));

        StompHeaderAccessor trame = tramesEnvoyees(1).get(0);
        assertThat(trame.getFirstNativeHeader(ErreursStomp.ENTETE_CODE)).isEqualTo("SESSION_REVOQUEE");
        assertThat(trame.getMessage()).isEqualTo("Session révoquée : veuillez vous reconnecter");
    }

    @Test
    @DisplayName("utilisateur sans session ouverte : rien n'est envoyé")
    void sansSession() {
        transaction.executeWithoutResult(statut -> fermeture.fermerSessions(UTILISATEUR, new CompteDesactiveException()));

        verify(registre).getUser(UTILISATEUR.toString());
        verifyNoInteractions(versLesClients);
    }

    @Test
    @DisplayName("transaction annulée, ou interrompue par une exception : aucune session fermée")
    void annulee() {
        connecte(UTILISATEUR, "session-1");

        transaction.executeWithoutResult(statut -> {
            fermeture.fermerSessions(UTILISATEUR, new CompteDesactiveException());
            statut.setRollbackOnly();
        });
        assertThatThrownBy(() -> transaction.executeWithoutResult(statut -> {
            fermeture.fermerSessions(UTILISATEUR, new CompteDesactiveException());
            throw new IllegalStateException("échec après la désactivation");
        })).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(versLesClients);
    }

    @Test
    @DisplayName("hors transaction : erreur de programmation, rien n'est fermé")
    void horsTransaction() {
        assertThatThrownBy(() -> fermeture.fermerSessions(UTILISATEUR, new CompteDesactiveException()))
            .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(versLesClients, registre);
    }

    @Test
    @DisplayName("échec d'envoi à une session : journalisé, les autres sessions sont fermées, l'appelant n'est pas en erreur")
    void echecDUneSession() {
        connecte(UTILISATEUR, "session-1", "session-2");
        when(versLesClients.send(any())).thenThrow(new MessageDeliveryException("canal arrêté")).thenReturn(true);

        assertThatCode(() -> transaction.executeWithoutResult(
            statut -> fermeture.fermerSessions(UTILISATEUR, new CompteDesactiveException()))).doesNotThrowAnyException();

        verify(versLesClients, times(2)).send(any());
    }

    private void connecte(UUID utilisateur, String... sessions) {
        SimpUser simpUser = mock(SimpUser.class);
        Set<SimpSession> ouvertes = new LinkedHashSet<>();
        for (String id : sessions) {
            SimpSession session = mock(SimpSession.class);
            when(session.getId()).thenReturn(id);
            ouvertes.add(session);
        }
        when(simpUser.getSessions()).thenReturn(ouvertes);
        when(registre.getUser(utilisateur.toString())).thenReturn(simpUser);
    }

    @SuppressWarnings("unchecked")
    private List<StompHeaderAccessor> tramesEnvoyees(int nombre) {
        ArgumentCaptor<Message<?>> envoyees = ArgumentCaptor.forClass(Message.class);
        verify(versLesClients, times(nombre)).send(envoyees.capture());
        return envoyees.getAllValues().stream().map(StompHeaderAccessor::wrap).toList();
    }
}
