package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemorySessionVideoStore;
import com.kartier.application.port.in.ConsulterSessionsVideoUseCase.Query;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.StatutSessionVideo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Journal des consultations vidéo d'une demande (#40), troisième critère de l'issue. */
class ConsulterSessionsVideoServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID AUTRE_DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID TIERS = UUID.randomUUID();
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemorySessionVideoStore sessions;
    private ConsulterSessionsVideoService service;

    @BeforeEach
    void setUp() {
        InMemoryDemandeStore demandes = new InMemoryDemandeStore();
        sessions = new InMemorySessionVideoStore();
        service = new ConsulterSessionsVideoService(demandes, sessions);
        demandes.existe(Demande.builder().id(DEMANDE).clientId(CLIENT).prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE).titre("Fuite sous l'évier")
            .statut(StatutDemande.EN_COURS).build());
    }

    private void journal() {
        SessionVideo refusee = SessionVideo.proposer(DEMANDE, CLIENT, PRESTATAIRE, T0)
            .refuser(PRESTATAIRE, T0.plusSeconds(10)).toBuilder().id(UUID.randomUUID()).build();
        SessionVideo terminee = SessionVideo.proposer(DEMANDE, PRESTATAIRE, CLIENT, T0.plusHours(1))
            .rejoindre(CLIENT, T0.plusHours(1).plusSeconds(15))
            .terminer(CLIENT, T0.plusHours(1).plusMinutes(12)).toBuilder().id(UUID.randomUUID()).build();
        sessions.existe(refusee);
        sessions.existe(terminee);
        sessions.existe(SessionVideo.proposer(AUTRE_DEMANDE, CLIENT, TIERS, T0.plusHours(2))
            .toBuilder().id(UUID.randomUUID()).build());
    }

    @Test
    @DisplayName("les deux participants lisent le journal, de la plus récente à la plus ancienne")
    void journalDesDeuxParticipants() {
        journal();

        for (UUID participant : new UUID[] {CLIENT, PRESTATAIRE}) {
            assertThat(service.execute(new Query(DEMANDE, participant)))
                .as("%s", participant)
                .extracting(SessionVideo::getStatut)
                .containsExactly(StatutSessionVideo.TERMINEE, StatutSessionVideo.REFUSEE);
        }
    }

    @Test
    @DisplayName("le journal ne contient que les sessions de la demande demandée")
    void journalCloisonneParDemande() {
        journal();

        assertThat(service.execute(new Query(DEMANDE, CLIENT)))
            .extracting(SessionVideo::getDemandeId).containsOnly(DEMANDE);
    }

    @Test
    @DisplayName("le journal porte l'issue et la durée de chaque session")
    void journalPorteIssueEtDuree() {
        journal();

        SessionVideo terminee = service.execute(new Query(DEMANDE, CLIENT)).get(0);
        assertThat(terminee.getInitiateurId()).isEqualTo(PRESTATAIRE);
        assertThat(terminee.duree()).as("durée de la conversation, pas de l'attente")
            .contains(java.time.Duration.ofMinutes(12).minusSeconds(15));
        SessionVideo refusee = service.execute(new Query(DEMANDE, CLIENT)).get(1);
        assertThat(refusee.duree()).as("une session refusée n'a pas de conversation").isEmpty();
    }

    @Test
    @DisplayName("une demande sans consultation a un journal vide, et non une erreur")
    void journalVide() {
        assertThat(service.execute(new Query(DEMANDE, CLIENT))).isEmpty();
    }

    @Test
    @DisplayName("un tiers ne lit pas le journal, et une demande inexistante donne le même refus")
    void tiersRefuse() {
        journal();

        assertThatThrownBy(() -> service.execute(new Query(DEMANDE, TIERS)))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Seuls le client et le prestataire de la demande peuvent ouvrir une consultation vidéo");
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), CLIENT)))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Seuls le client et le prestataire de la demande peuvent ouvrir une consultation vidéo");
    }
}
