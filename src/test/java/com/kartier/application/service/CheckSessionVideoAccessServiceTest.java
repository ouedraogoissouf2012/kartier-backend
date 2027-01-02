package com.kartier.application.service;

import com.kartier.application.fake.InMemorySessionVideoStore;
import com.kartier.application.port.in.CheckSessionVideoAccessUseCase.Query;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.model.video.SessionVideo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Autorise l'abonnement STOMP à une session de consultation vidéo (#40) : ses deux participants, personne d'autre. */
class CheckSessionVideoAccessServiceTest {

    private static final UUID SESSION = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemorySessionVideoStore sessions;
    private CheckSessionVideoAccessService service;

    @BeforeEach
    void setUp() {
        sessions = new InMemorySessionVideoStore();
        service = new CheckSessionVideoAccessService(sessions);
        sessions.existe(proposee());
    }

    private static SessionVideo proposee() {
        return SessionVideo.proposer(DEMANDE, CLIENT, PRESTATAIRE, T0).toBuilder().id(SESSION).build();
    }

    @Test
    @DisplayName("les deux participants peuvent s'abonner")
    void participantsAutorises() {
        assertThatCode(() -> service.execute(new Query(SESSION, CLIENT))).doesNotThrowAnyException();
        assertThatCode(() -> service.execute(new Query(SESSION, PRESTATAIRE))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("un tiers est refusé, comme une session inexistante et un abonné sans identité")
    void tiersRefuse() {
        assertThatThrownBy(() -> service.execute(new Query(SESSION, UUID.randomUUID())))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Cette consultation vidéo ne vous est pas accessible");
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Cette consultation vidéo ne vous est pas accessible");
        assertThatThrownBy(() -> service.execute(new Query(SESSION, null)))
            .isInstanceOf(AccesSessionVideoRefuseException.class);
    }

    /**
     * L'abonnement ne dépend pas de l'état : un participant s'abonne avant de répondre, et reste abonné après la fin
     * pour recevoir l'annonce de clôture. Sans cela, il raccrocherait sans jamais apprendre que l'autre a raccroché.
     */
    @Test
    @DisplayName("une session close ou expirée reste écoutable par ses participants")
    void sessionCloseResteEcoutable() {
        sessions.existe(proposee().terminer(CLIENT, T0.plusMinutes(5)));
        assertThatCode(() -> service.execute(new Query(SESSION, PRESTATAIRE))).doesNotThrowAnyException();

        sessions.existe(proposee());
        assertThatCode(() -> service.execute(new Query(SESSION, PRESTATAIRE))).doesNotThrowAnyException();
    }
}
