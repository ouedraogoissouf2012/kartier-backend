package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemorySessionVideoStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.OuvrirSessionVideoUseCase.Command;
import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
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

/**
 * Ouverture d'une consultation vidéo (#40) : réservée aux deux participants de la demande — c'est le critère central
 * de l'issue — sur une demande encore active, et une seule session vivante à la fois.
 */
class OuvrirSessionVideoServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID TIERS = UUID.randomUUID();
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemoryDemandeStore demandes;
    private InMemorySessionVideoStore sessions;
    private RecordingNotificationPort notifications;
    private HorlogeDeTest horloge;
    private OuvrirSessionVideoService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        sessions = new InMemorySessionVideoStore();
        notifications = new RecordingNotificationPort();
        horloge = new HorlogeDeTest(T0);
        service = new OuvrirSessionVideoService(demandes, sessions, sessions, notifications, horloge);
        demandes.existe(demande(StatutDemande.EN_COURS, PRESTATAIRE));
    }

    private static Demande demande(StatutDemande statut, UUID prestataireId) {
        return Demande.builder().id(DEMANDE).clientId(CLIENT).prestataireId(prestataireId)
            .categorie(CategorieService.PLOMBERIE).titre("Fuite sous l'évier").statut(statut).build();
    }

    @Test
    @DisplayName("le client ouvre une session : elle est proposée au prestataire, qui est notifié")
    void clientOuvre() {
        SessionVideo session = service.execute(new Command(DEMANDE, CLIENT));

        assertThat(session.getId()).as("identifiant attribué à l'écriture").isNotNull();
        assertThat(session.getDemandeId()).isEqualTo(DEMANDE);
        assertThat(session.getInitiateurId()).isEqualTo(CLIENT);
        assertThat(session.getDestinataireId()).isEqualTo(PRESTATAIRE);
        assertThat(session.getStatut()).isEqualTo(StatutSessionVideo.PROPOSEE);
        assertThat(session.getProposeeLe()).isEqualTo(T0);
        assertThat(notifications.envoyees()).extracting(Notification::destinataireId).containsExactly(PRESTATAIRE);
        assertThat(notifications.envoyees().get(0).message())
            .as("le délai d'expiration est annoncé, repris de la règle du domaine")
            .contains(String.valueOf(SessionVideo.DELAI_DE_REPONSE.toMinutes()));
    }

    @Test
    @DisplayName("le prestataire ouvre aussi : la consultation va dans les deux sens")
    void prestataireOuvre() {
        SessionVideo session = service.execute(new Command(DEMANDE, PRESTATAIRE));

        assertThat(session.getInitiateurId()).isEqualTo(PRESTATAIRE);
        assertThat(session.getDestinataireId()).isEqualTo(CLIENT);
        assertThat(notifications.envoyees()).extracting(Notification::destinataireId).containsExactly(CLIENT);
    }

    @Test
    @DisplayName("un tiers n'ouvre rien, et n'apprend pas si la demande existe")
    void tiersRefuse() {
        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, TIERS)))
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Seuls le client et le prestataire de la demande peuvent ouvrir une consultation vidéo");
        assertThatThrownBy(() -> service.execute(new Command(UUID.randomUUID(), CLIENT)))
            .as("demande inexistante : le même refus, au mot près")
            .isInstanceOf(AccesSessionVideoRefuseException.class)
            .hasMessage("Seuls le client et le prestataire de la demande peuvent ouvrir une consultation vidéo");
        assertThat(sessions.enregistrements()).isEmpty();
    }

    @Test
    @DisplayName("une demande terminée ou annulée n'ouvre plus de consultation")
    void demandeClose() {
        for (StatutDemande statut : new StatutDemande[] {StatutDemande.TERMINEE, StatutDemande.ANNULEE}) {
            demandes.existe(demande(statut, PRESTATAIRE));

            assertThatThrownBy(() -> service.execute(new Command(DEMANDE, CLIENT)))
                .as("%s", statut)
                .isInstanceOf(ConflitSessionVideoException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.DEMANDE_CLOSE_POUR_CONSULTATION);
        }
        assertThat(sessions.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("une demande sans prestataire n'a personne à inviter")
    void demandeSansPrestataire() {
        demandes.existe(demande(StatutDemande.OUVERTE, null));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, CLIENT)))
            .isInstanceOf(ConflitSessionVideoException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.AUCUN_AUTRE_PARTICIPANT_A_CONSULTER);
        assertThat(sessions.enregistrements()).isEmpty();
    }

    @Test
    @DisplayName("une seule session vivante par demande : la seconde est refusée")
    void uneSeuleSessionVivante() {
        service.execute(new Command(DEMANDE, CLIENT));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE)))
            .isInstanceOf(ConflitSessionVideoException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.SESSION_VIDEO_DEJA_OUVERTE);
        assertThat(sessions.enregistrements()).hasSize(1);
        assertThat(notifications.envoyees()).as("aucune notification pour une ouverture refusée").hasSize(1);
    }

    @Test
    @DisplayName("une proposition expirée libère la demande : une nouvelle session s'ouvre")
    void propositionExpireeLibereLaDemande() {
        SessionVideo premiere = service.execute(new Command(DEMANDE, CLIENT));
        horloge.regler(T0.plus(SessionVideo.DELAI_DE_REPONSE).plusSeconds(1));

        SessionVideo seconde = service.execute(new Command(DEMANDE, CLIENT));

        assertThat(seconde.getId()).isNotEqualTo(premiere.getId());
        assertThat(sessions.enregistrements()).hasSize(2);
    }

    @Test
    @DisplayName("une session close libère la demande, sans attendre l'expiration")
    void sessionCloseLibereLaDemande() {
        SessionVideo premiere = service.execute(new Command(DEMANDE, CLIENT));
        sessions.enregistrerTransition(StatutSessionVideo.PROPOSEE,
            premiere.refuser(PRESTATAIRE, T0.plusSeconds(5)));

        assertThat(service.execute(new Command(DEMANDE, CLIENT)).getId()).isNotEqualTo(premiere.getId());
    }

    /**
     * Si la même personne est client et prestataire de sa demande, {@code Demande#participant} ne lui reconnaît que
     * les droits du client : l'autre participant est alors le prestataire, c'est-à-dire elle-même. Il n'y a personne
     * à appeler, et le domaine refuse une session avec soi-même : le use case doit s'arrêter avant.
     */
    @Test
    @DisplayName("client et prestataire confondus : aucune consultation, et pas d'erreur technique")
    void clientEgalPrestataire() {
        demandes.existe(demande(StatutDemande.EN_COURS, CLIENT));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, CLIENT)))
            .isInstanceOf(ConflitSessionVideoException.class)
            .hasFieldOrPropertyWithValue("code", CodeRefus.AUCUN_AUTRE_PARTICIPANT_A_CONSULTER);
    }
}
