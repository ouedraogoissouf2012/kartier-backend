package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemorySessionVideoStore;
import com.kartier.application.fake.RecordingDiffusionVideo;
import com.kartier.application.port.in.TerminerSessionVideoUseCase.Command;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Fin d'une consultation vidéo (#40) : l'un ou l'autre raccroche, et le journal garde la durée. */
class TerminerSessionVideoServiceTest {

    private static final UUID SESSION = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID TIERS = UUID.randomUUID();
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemorySessionVideoStore sessions;
    private RecordingDiffusionVideo diffusion;
    private HorlogeDeTest horloge;
    private TerminerSessionVideoService service;

    @BeforeEach
    void setUp() {
        sessions = new InMemorySessionVideoStore();
        diffusion = new RecordingDiffusionVideo();
        horloge = new HorlogeDeTest(T0.plusMinutes(8));
        service = new TerminerSessionVideoService(sessions, sessions, diffusion, horloge);
    }

    private static SessionVideo proposee() {
        return SessionVideo.proposer(DEMANDE, CLIENT, PRESTATAIRE, T0).toBuilder().id(SESSION).build();
    }

    private SessionVideo enCours() {
        SessionVideo enCours = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20));
        sessions.existe(enCours);
        return enCours;
    }

    @Test
    @DisplayName("le destinataire raccroche : la session est terminée, sa durée est celle de la conversation")
    void destinataireRaccroche() {
        enCours();

        SessionVideo session = service.execute(new Command(SESSION, PRESTATAIRE));

        assertThat(session.getStatut()).isEqualTo(StatutSessionVideo.TERMINEE);
        assertThat(session.getCloseLe()).isEqualTo(T0.plusMinutes(8));
        assertThat(session.duree()).contains(Duration.ofMinutes(8).minusSeconds(20));
        assertThat(diffusion.etats()).extracting(SessionVideo::getStatut)
            .containsExactly(StatutSessionVideo.TERMINEE);
    }

    @Test
    @DisplayName("l'initiateur raccroche aussi")
    void initiateurRaccroche() {
        enCours();

        assertThat(service.execute(new Command(SESSION, CLIENT)).getStatut())
            .isEqualTo(StatutSessionVideo.TERMINEE);
    }

    @Test
    @DisplayName("l'initiateur retire sa proposition sans réponse : la session n'a pas de durée")
    void retirerSaProposition() {
        sessions.existe(proposee());

        SessionVideo session = service.execute(new Command(SESSION, CLIENT));

        assertThat(session.getStatut()).isEqualTo(StatutSessionVideo.TERMINEE);
        assertThat(session.getRejointeLe()).isNull();
        assertThat(session.duree()).as("jamais rejointe : aucune conversation à mesurer").isEmpty();
    }

    @Test
    @DisplayName("un tiers ne termine rien, et une session inexistante donne le même refus")
    void tiersRefuse() {
        enCours();

        assertThatThrownBy(() -> service.execute(new Command(SESSION, TIERS)))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Cette consultation vidéo ne vous est pas accessible");
        assertThatThrownBy(() -> service.execute(new Command(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Cette consultation vidéo ne vous est pas accessible");
        assertThat(sessions.enregistrements()).isEmpty();
        assertThat(diffusion.etats()).isEmpty();
    }

    @Test
    @DisplayName("une session déjà close ne se termine pas de nouveau")
    void terminerDeuxFois() {
        enCours();
        service.execute(new Command(SESSION, CLIENT));

        assertThatThrownBy(() -> service.execute(new Command(SESSION, PRESTATAIRE)))
            .isInstanceOf(ConflitSessionVideoException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.TRANSITION_SESSION_VIDEO_IMPOSSIBLE);
    }

    /**
     * Une proposition expirée est « morte » pour l'ouverture d'une nouvelle session, mais reste PROPOSEE en base :
     * la terminer la referme proprement, et c'est ce qui permet de nettoyer le journal.
     */
    @Test
    @DisplayName("une proposition expirée se termine encore : elle se referme sans expiration enregistrée")
    void terminerUneProposionExpiree() {
        sessions.existe(proposee());
        horloge.regler(T0.plus(SessionVideo.DELAI_DE_REPONSE).plusMinutes(5));

        assertThat(service.execute(new Command(SESSION, CLIENT)).getStatut())
            .isEqualTo(StatutSessionVideo.TERMINEE);
    }

    @Test
    @DisplayName("raccrochage concurrent : la seconde écriture est refusée, rien n'est diffusé")
    void raccrochageConcurrent() {
        enCours();
        sessions.echouerAuProchainEnregistrement(ConflitSessionVideoException.sessionModifiee());

        assertThatThrownBy(() -> service.execute(new Command(SESSION, CLIENT)))
            .isInstanceOf(ConflitSessionVideoException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.MODIFICATION_CONCURRENTE);
        assertThat(diffusion.etats()).isEmpty();
    }
}
