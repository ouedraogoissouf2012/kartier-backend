package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryDevisStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.ProposerDevisUseCase.Command;
import com.kartier.domain.exception.AccesDevisRefuseException;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.exception.DevisInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proposition d'un devis (#49) : orchestration (contrôles, remplacement du devis en attente, enregistrement,
 * notification du client). Les règles détaillées sont dans {@code DevisTest}.
 */
class ProposerDevisServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID INTRUS = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 24, 10, 0);

    private InMemoryDemandeStore demandes;
    private InMemoryDevisStore devis;
    private RecordingNotificationPort notifications;
    private ProposerDevisService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        devis = new InMemoryDevisStore();
        notifications = new RecordingNotificationPort();
        Clock horloge = Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new ProposerDevisService(demandes, devis, devis, notifications, horloge);
    }

    @Test
    @DisplayName("premier devis : enregistré au nom du prestataire, daté par l'horloge, et le client est notifié")
    void premierDevis() {
        demandes.existe(demande(StatutDemande.OUVERTE));

        Devis propose = service.execute(new Command(DEMANDE, PRESTATAIRE, 25_000, "Remplacement du siphon"));

        assertThat(propose.getId()).isNotNull();
        assertThat(propose.getDemandeId()).isEqualTo(DEMANDE);
        assertThat(propose.getPrestataireId()).isEqualTo(PRESTATAIRE);
        assertThat(propose.getMontantXof()).isEqualTo(25_000);
        assertThat(propose.getStatut()).isEqualTo(StatutDevis.PROPOSE);
        assertThat(propose.getProposeLe()).isEqualTo(MAINTENANT);
        assertThat(propose.getExpireLe()).isEqualTo(MAINTENANT.plusDays(30));
        assertThat(devis.ajouts()).containsExactly(propose);
        assertThat(devis.clotures()).isEmpty();
        assertThat(notifications.envoyees()).containsExactly(
            new Notification(CLIENT, "Nouveau devis", "Devis de 25 000 FCFA proposé pour : Fuite sous l'évier"));
    }

    @Test
    @DisplayName("un devis encore en attente est remplacé : il passe à REMPLACE, le nouveau est le seul actif")
    void remplaceLeDevisEnAttente() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        Devis precedent = devisExistant(StatutDevis.PROPOSE);
        devis.existe(precedent);

        Devis nouveau = service.execute(new Command(DEMANDE, PRESTATAIRE, 30_000, "Siphon et joints"));

        assertThat(devis.clotures()).singleElement().satisfies(remplace -> {
            assertThat(remplace.getId()).isEqualTo(precedent.getId());
            assertThat(remplace.getStatut()).isEqualTo(StatutDevis.REMPLACE);
            assertThat(remplace.getClotureLe()).isEqualTo(MAINTENANT);
        });
        assertThat(devis.findActifByDemandeId(DEMANDE)).contains(nouveau);
        assertThat(notifications.envoyees()).containsExactly(new Notification(CLIENT, "Devis modifié",
            "Le prestataire a remplacé son devis par un nouveau de 30 000 FCFA pour : Fuite sous l'évier"));
    }

    @Test
    @DisplayName("après un refus, le prestataire peut proposer un nouveau devis")
    void nouveauDevisApresRefus() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisExistant(StatutDevis.REFUSE));

        Devis nouveau = service.execute(new Command(DEMANDE, PRESTATAIRE, 20_000, "Siphon seul"));

        assertThat(nouveau.getStatut()).isEqualTo(StatutDevis.PROPOSE);
        assertThat(devis.clotures()).isEmpty();
        assertThat(notifications.envoyees()).extracting(Notification::titre).containsExactly("Nouveau devis");
    }

    @Test
    @DisplayName("un devis accepté n'est plus modifiable : aucune nouvelle proposition, rien n'est écrit ni notifié")
    void devisDejaAccepte() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        devis.existe(devisExistant(StatutDevis.ACCEPTE));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 30_000, "Siphon et joints")))
            .isInstanceOf(ConflitDevisException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("demande introuvable et demande d'un autre : même refus, pour ne rien révéler (IDOR)")
    void demandeIntrouvableOuEtrangere() {
        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 25_000, "Travaux")))
            .isInstanceOf(AccesDevisRefuseException.class)
            .hasMessage("Demande inaccessible");

        demandes.existe(demande(StatutDemande.OUVERTE));
        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, INTRUS, 25_000, "Travaux")))
            .isInstanceOf(AccesDevisRefuseException.class)
            .hasMessage("Demande inaccessible");
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("le client de la demande ne peut pas proposer : refusé, le devis en attente n'est pas touché")
    void clientRefuse() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisExistant(StatutDevis.PROPOSE));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, CLIENT, 1, "Je fixe mon prix")))
            .isInstanceOf(AccesDevisRefuseException.class);
        assertRienNEstEcritNiNotifie();
    }

    @ParameterizedTest(name = "demande {0}")
    @EnumSource(value = StatutDemande.class, names = {"TERMINEE", "ANNULEE"})
    @DisplayName("demande terminée ou annulée : refusé, rien n'est écrit ni notifié")
    void demandeFermee(StatutDemande statut) {
        demandes.existe(demande(statut));
        devis.existe(devisExistant(StatutDevis.PROPOSE));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 25_000, "Travaux")))
            .isInstanceOf(ConflitDevisException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("montant invalide : refusé avant toute écriture, le devis en attente n'est pas remplacé")
    void montantInvalide() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisExistant(StatutDevis.PROPOSE));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 0, "Travaux")))
            .isInstanceOf(DevisInvalideException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("aucune notification si l'enregistrement échoue (autre devis enregistré entre-temps)")
    void pasDeNotificationSiLAjoutEchoue() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.echouerAuProchainAjout(new ConflitDevisException("un autre devis vient d'être proposé"));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 25_000, "Travaux")))
            .isInstanceOf(ConflitDevisException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("si le devis en attente vient d'être clos par le client, la proposition échoue sans notification")
    void pasDeNotificationSiLeRemplacementEchoue() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisExistant(StatutDevis.PROPOSE));
        devis.echouerALaProchaineCloture(new ConflitDevisException("le devis vient d'être accepté"));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, 30_000, "Travaux")))
            .isInstanceOf(ConflitDevisException.class);
        assertThat(devis.ajouts()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    private void assertRienNEstEcritNiNotifie() {
        assertThat(devis.ajouts()).isEmpty();
        assertThat(devis.clotures()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    private static Devis devisExistant(StatutDevis statut) {
        LocalDateTime proposeLe = MAINTENANT.minusDays(2);
        return Devis.builder()
            .id(UUID.randomUUID())
            .demandeId(DEMANDE)
            .prestataireId(PRESTATAIRE)
            .montantXof(25_000)
            .description("Remplacement du siphon")
            .statut(statut)
            .proposeLe(proposeLe)
            .expireLe(proposeLe.plusDays(30))
            .clotureLe(statut == StatutDevis.PROPOSE ? null : MAINTENANT.minusDays(1))
            .build();
    }

    private static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .clientNom("Awa Koné")
            .prestataireId(PRESTATAIRE)
            .prestataireNom("Yao Kouassi")
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(statut)
            .build();
    }
}
