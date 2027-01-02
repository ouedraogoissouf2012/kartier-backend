package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemorySessionVideoStore;
import com.kartier.application.fake.RecordingDiffusionVideo;
import com.kartier.application.fake.RecordingDiffusionVideo.SignalDiffuse;
import com.kartier.application.port.in.TransmettreSignalVideoUseCase.Command;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.SignalVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import com.kartier.domain.model.video.TypeSignal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Relais d'un signal de négociation WebRTC (#40) : l'émetteur participe, la session est ouverte, et le contenu passe
 * tel quel — sans être lu, sans être écrit.
 */
class TransmettreSignalVideoServiceTest {

    private static final UUID SESSION = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID TIERS = UUID.randomUUID();
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0);
    private static final SignalVideo OFFRE =
        new SignalVideo(TypeSignal.OFFRE, "v=0\r\no=- 42 2 IN IP4 127.0.0.1\r\n");

    private InMemorySessionVideoStore sessions;
    private RecordingDiffusionVideo diffusion;
    private HorlogeDeTest horloge;
    private TransmettreSignalVideoService service;

    @BeforeEach
    void setUp() {
        sessions = new InMemorySessionVideoStore();
        diffusion = new RecordingDiffusionVideo();
        horloge = new HorlogeDeTest(T0.plusSeconds(5));
        service = new TransmettreSignalVideoService(sessions, diffusion, horloge);
        sessions.existe(proposee());
    }

    private static SessionVideo proposee() {
        return SessionVideo.proposer(DEMANDE, CLIENT, PRESTATAIRE, T0).toBuilder().id(SESSION).build();
    }

    @Test
    @DisplayName("l'offre de l'initiateur est relayée telle quelle, dès la proposition")
    void offreRelayeeDesLaProposition() {
        service.execute(new Command(SESSION, CLIENT, OFFRE));

        assertThat(diffusion.signaux()).hasSize(1);
        SignalDiffuse diffuse = diffusion.signaux().get(0);
        assertThat(diffuse.emetteurId()).isEqualTo(CLIENT);
        assertThat(diffuse.session().getId()).isEqualTo(SESSION);
        assertThat(diffuse.signal()).as("le contenu n'est ni lu ni transformé").isEqualTo(OFFRE);
    }

    @Test
    @DisplayName("le destinataire répond par son propre signal")
    void reponseDuDestinataire() {
        sessions.existe(proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(3)));

        service.execute(new Command(SESSION, PRESTATAIRE, new SignalVideo(TypeSignal.REPONSE, "v=0\r\n")));

        assertThat(diffusion.signaux()).extracting(SignalDiffuse::emetteurId).containsExactly(PRESTATAIRE);
    }

    @Test
    @DisplayName("un tiers n'émet rien, et une session inexistante donne le même refus")
    void tiersRefuse() {
        assertThatThrownBy(() -> service.execute(new Command(SESSION, TIERS, OFFRE)))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Cette consultation vidéo ne vous est pas accessible");
        assertThatThrownBy(() -> service.execute(new Command(UUID.randomUUID(), CLIENT, OFFRE)))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Cette consultation vidéo ne vous est pas accessible");
        assertThat(diffusion.signaux()).isEmpty();
    }

    @Test
    @DisplayName("plus aucun signal ne circule après la fin ou le refus")
    void plusDeSignalApresLaFin() {
        for (StatutSessionVideo clos : new StatutSessionVideo[] {StatutSessionVideo.TERMINEE,
            StatutSessionVideo.REFUSEE}) {
            sessions.existe(proposee().toBuilder().statut(clos).closeLe(T0.plusSeconds(4)).build());

            assertThatThrownBy(() -> service.execute(new Command(SESSION, CLIENT, OFFRE)))
                .as("%s", clos)
                .isInstanceOf(ConflitSessionVideoException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.SESSION_VIDEO_CLOSE);
        }
        assertThat(diffusion.signaux()).isEmpty();
    }

    @Test
    @DisplayName("une proposition expirée ne relaie plus rien")
    void propositionExpiree() {
        horloge.regler(T0.plus(SessionVideo.DELAI_DE_REPONSE).plusSeconds(1));

        assertThatThrownBy(() -> service.execute(new Command(SESSION, CLIENT, OFFRE)))
            .isInstanceOf(ConflitSessionVideoException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.SESSION_VIDEO_EXPIREE);
        assertThat(diffusion.signaux()).isEmpty();
    }

    /**
     * Le relais ne laisse aucune trace : ni la session, ni une ligne de journal ne sont écrites. Le contenu d'une
     * offre SDP porte les adresses IP des deux appareils (ADR 0019).
     */
    @Test
    @DisplayName("un relais n'écrit rien")
    void relaisSansEcriture() {
        service.execute(new Command(SESSION, CLIENT, OFFRE));
        service.execute(new Command(SESSION, CLIENT, new SignalVideo(TypeSignal.CANDIDAT, "candidate:1 1 UDP")));

        assertThat(sessions.enregistrements()).isEmpty();
        assertThat(diffusion.signaux()).hasSize(2);
    }
}
