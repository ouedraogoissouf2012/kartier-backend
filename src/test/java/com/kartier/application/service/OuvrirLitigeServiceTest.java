package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.OuvrirLitigeUseCase;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.LitigeInvalideException;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.MotifLitige;
import com.kartier.domain.model.litige.StatutLitige;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ouverture d'un litige (#9) : la demande est verrouillée (les ouvertures concurrentes, et la future libération des
 * fonds par #5, s'exécutent l'une après l'autre), les règles sont celles du domaine, la partie mise en cause est
 * notifiée, et elle seule.
 */
class OuvrirLitigeServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID TIERS = UUID.fromString("99999999-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 10, 0);

    private InMemoryDemandeStore demandes;
    private InMemoryLitigeStore litiges;
    private RecordingNotificationPort notifications;
    private HorlogeDeTest horloge;
    private OuvrirLitigeService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        litiges = new InMemoryLitigeStore();
        notifications = new RecordingNotificationPort();
        horloge = new HorlogeDeTest(MAINTENANT);
        service = new OuvrirLitigeService(demandes, litiges, litiges, notifications, horloge);
        demandes.existe(Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.EN_COURS, MAINTENANT.minusDays(1)));
    }

    @Test
    @DisplayName("le client ouvre : litige OPEN enregistré à l'heure de l'horloge, demande verrouillée, prestataire notifié")
    void parLeClient() {
        Litige ouvert = service.execute(commande(CLIENT, MotifLitige.PRESTATION_NON_CONFORME));

        assertThat(ouvert.getId()).isNotNull();
        assertThat(ouvert.getStatut()).isEqualTo(StatutLitige.OPEN);
        assertThat(ouvert.getAuteurId()).isEqualTo(CLIENT);
        assertThat(ouvert.getRoleAuteur()).isEqualTo(ParticipantDemande.CLIENT);
        assertThat(ouvert.getOuvertLe()).isEqualTo(MAINTENANT);
        assertThat(litiges.ajouts()).containsExactly(ouvert);
        assertThat(demandes.verrouillees()).containsExactly(DEMANDE);
        assertThat(notifications.envoyees()).containsExactly(new Notification(PRESTATAIRE, "Litige ouvert",
            "Un litige a été ouvert sur la demande « Chauffe-eau qui fuit » (prestation non conforme). "
                + "Répondez à l'autre partie, ou demandez la médiation de Kartier."));
    }

    @Test
    @DisplayName("le prestataire ouvre : c'est le client qui est notifié")
    void parLePrestataire() {
        service.execute(commande(PRESTATAIRE, MotifLitige.NON_PAIEMENT));

        assertThat(notifications.envoyees()).extracting(Notification::destinataireId).containsExactly(CLIENT);
        assertThat(notifications.envoyees().get(0).message()).contains("(non-paiement)");
    }

    @Test
    @DisplayName("demande inexistante ou tiers : même refus (403), rien n'est écrit ni notifié")
    void inaccessible() {
        assertThatThrownBy(() -> service.execute(new OuvrirLitigeUseCase.Command(UUID.randomUUID(), CLIENT,
            MotifLitige.AUTRE, Litiges.DESCRIPTION)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Demande inaccessible");
        assertThatThrownBy(() -> service.execute(commande(TIERS, MotifLitige.AUTRE)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Demande inaccessible");

        assertThat(litiges.tous()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("les litiges déjà enregistrés sur la demande sont pris en compte : un second litige en cours est refusé (409)")
    void litigeDejaEnCours() {
        litiges.existe(Litiges.ouvert(UUID.randomUUID(), demandes.findById(DEMANDE).orElseThrow(), PRESTATAIRE,
            MAINTENANT.minusHours(1)));

        assertThatThrownBy(() -> service.execute(commande(CLIENT, MotifLitige.AUTRE)))
            .isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.LITIGE_EN_COURS);
        assertThat(litiges.ajouts()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("le délai de signalement se compte à l'heure de l'horloge : 7 jours après la clôture, c'est trop tard")
    void delaiALHeureDeLHorloge() {
        demandes.existe(Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, MAINTENANT.minusDays(6)));
        assertThat(service.execute(commande(CLIENT, MotifLitige.AUTRE)).getStatut()).isEqualTo(StatutLitige.OPEN);

        UUID autre = UUID.randomUUID();
        demandes.existe(Litiges.demande(autre, CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, MAINTENANT.minusDays(7)));
        assertThatThrownBy(() -> service.execute(new OuvrirLitigeUseCase.Command(autre, CLIENT, MotifLitige.AUTRE,
            Litiges.DESCRIPTION)))
            .isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.DELAI_DE_SIGNALEMENT_DEPASSE);
    }

    @Test
    @DisplayName("saisie invalide (400) : rien n'est écrit")
    void saisieInvalide() {
        assertThatThrownBy(() -> service.execute(commande(CLIENT, MotifLitige.NON_PAIEMENT)))
            .isInstanceOf(LitigeInvalideException.class);
        assertThat(litiges.tous()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("refus de la base (ouverture concurrente) : l'erreur remonte, aucune notification")
    void refusDeLaBase() {
        Litige concurrent = Litiges.ouvert(null, demandes.findById(DEMANDE).orElseThrow(), PRESTATAIRE, MAINTENANT);
        InMemoryLitigeStore base = new InMemoryLitigeStore();
        base.ajouter(concurrent);
        // Lecture vide (le concurrent n'était pas encore validé), écriture refusée par l'index unique.
        service = new OuvrirLitigeService(demandes, new InMemoryLitigeStore(), base, notifications, horloge);

        assertThatThrownBy(() -> service.execute(commande(CLIENT, MotifLitige.AUTRE)))
            .isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.MODIFICATION_CONCURRENTE);
        assertThat(notifications.envoyees()).isEmpty();
    }

    private static OuvrirLitigeUseCase.Command commande(UUID auteur, MotifLitige motif) {
        return new OuvrirLitigeUseCase.Command(DEMANDE, auteur, motif, Litiges.DESCRIPTION);
    }
}
