package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemorySessionVideoStore;
import com.kartier.application.fake.RecordingDiffusionVideo;
import com.kartier.application.port.in.RepondreSessionVideoUseCase.Command;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.exception.ReponseSessionVideoInvalideException;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Réponse du destinataire à une proposition de consultation vidéo (#40) : rejoindre ou décliner. */
class RepondreSessionVideoServiceTest {

    private static final UUID SESSION = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID TIERS = UUID.randomUUID();
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemorySessionVideoStore sessions;
    private RecordingDiffusionVideo diffusion;
    private HorlogeDeTest horloge;
    private RepondreSessionVideoService service;

    @BeforeEach
    void setUp() {
        sessions = new InMemorySessionVideoStore();
        diffusion = new RecordingDiffusionVideo();
        horloge = new HorlogeDeTest(T0.plusSeconds(20));
        service = new RepondreSessionVideoService(sessions, sessions, diffusion, horloge);
        sessions.existe(proposee());
    }

    private static SessionVideo proposee() {
        return SessionVideo.proposer(DEMANDE, CLIENT, PRESTATAIRE, T0).toBuilder().id(SESSION).build();
    }

    @Test
    @DisplayName("le destinataire rejoint : la session passe en cours et le nouvel état est diffusé")
    void rejoindre() {
        SessionVideo session = service.execute(new Command(SESSION, PRESTATAIRE, StatutSessionVideo.EN_COURS));

        assertThat(session.getStatut()).isEqualTo(StatutSessionVideo.EN_COURS);
        assertThat(session.getRejointeLe()).isEqualTo(T0.plusSeconds(20));
        assertThat(diffusion.etats()).extracting(SessionVideo::getStatut)
            .containsExactly(StatutSessionVideo.EN_COURS);
        assertThat(diffusion.signaux()).isEmpty();
    }

    @Test
    @DisplayName("le destinataire décline : la session est close et l'initiateur en est averti")
    void decliner() {
        SessionVideo session = service.execute(new Command(SESSION, PRESTATAIRE, StatutSessionVideo.REFUSEE));

        assertThat(session.getStatut()).isEqualTo(StatutSessionVideo.REFUSEE);
        assertThat(session.getCloseLe()).isEqualTo(T0.plusSeconds(20));
        assertThat(diffusion.etats()).extracting(SessionVideo::getStatut)
            .containsExactly(StatutSessionVideo.REFUSEE);
    }

    @Test
    @DisplayName("l'initiateur ne répond pas à sa propre proposition, un tiers non plus")
    void reponseReserveeAuDestinataire() {
        assertThatThrownBy(() -> service.execute(new Command(SESSION, CLIENT, StatutSessionVideo.EN_COURS)))
            .isInstanceOf(AccesSessionVideoRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Command(SESSION, TIERS, StatutSessionVideo.EN_COURS)))
            .isInstanceOf(AccesSessionVideoRefuseException.class);
        assertThat(sessions.enregistrements()).isEmpty();
        assertThat(diffusion.etats()).isEmpty();
    }

    @Test
    @DisplayName("session inexistante : le même refus qu'un tiers, rien n'est révélé")
    void sessionInexistante() {
        assertThatThrownBy(() -> service.execute(
            new Command(UUID.randomUUID(), PRESTATAIRE, StatutSessionVideo.EN_COURS)))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Cette consultation vidéo ne vous est pas accessible");
    }

    @Test
    @DisplayName("une cible hors rejoindre/décliner est une saisie invalide")
    void cibleInvalide() {
        assertThatThrownBy(() -> service.execute(new Command(SESSION, PRESTATAIRE, StatutSessionVideo.TERMINEE)))
            .isInstanceOf(ReponseSessionVideoInvalideException.class);
        assertThat(sessions.enregistrements()).isEmpty();
    }

    @Test
    @DisplayName("une proposition expirée ne se rejoint plus")
    void propositionExpiree() {
        horloge.regler(T0.plus(SessionVideo.DELAI_DE_REPONSE).plusSeconds(1));

        assertThatThrownBy(() -> service.execute(new Command(SESSION, PRESTATAIRE, StatutSessionVideo.EN_COURS)))
            .isInstanceOf(ConflitSessionVideoException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.SESSION_VIDEO_EXPIREE);
        assertThat(diffusion.etats()).isEmpty();
    }

    /**
     * Le service enregistre sous condition du statut lu. Deux réponses simultanées liraient toutes deux PROPOSEE ;
     * la seconde écriture ne trouve plus cet état et reçoit 409 plutôt que d'écraser la première.
     */
    @Test
    @DisplayName("deux réponses concurrentes : la seconde est refusée par l'écriture conditionnelle")
    void reponseConcurrente() {
        sessions.echouerAuProchainEnregistrement(ConflitSessionVideoException.sessionModifiee());

        assertThatThrownBy(() -> service.execute(new Command(SESSION, PRESTATAIRE, StatutSessionVideo.EN_COURS)))
            .isInstanceOf(ConflitSessionVideoException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.MODIFICATION_CONCURRENTE);
        assertThat(diffusion.etats()).as("rien n'est diffusé si rien n'est écrit").isEmpty();
    }

    @Test
    @DisplayName("une session déjà rejointe ne se rejoint pas deux fois")
    void repondreDeuxFois() {
        service.execute(new Command(SESSION, PRESTATAIRE, StatutSessionVideo.EN_COURS));

        assertThatThrownBy(() -> service.execute(new Command(SESSION, PRESTATAIRE, StatutSessionVideo.EN_COURS)))
            .isInstanceOf(ConflitSessionVideoException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.TRANSITION_SESSION_VIDEO_IMPOSSIBLE);
    }
}
