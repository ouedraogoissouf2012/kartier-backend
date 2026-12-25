package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryDevisStore;
import com.kartier.application.fake.InMemorySequestreStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.AccepterDevisUseCase.Command;
import com.kartier.domain.exception.AccesDevisRefuseException;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutSequestre;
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
 * Acceptation d'un devis par le client de la demande (#49) : le montant accepté est figé, le séquestre des fonds
 * s'ouvre en attente de paiement (#5), le prestataire est notifié. Les règles détaillées sont dans {@code DevisTest}
 * et {@code SequestreTest}.
 */
class AccepterDevisServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID DEVIS = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID INTRUS = UUID.randomUUID();
    private static final LocalDateTime PROPOSE_LE = LocalDateTime.of(2026, 12, 20, 8, 0);
    private static final LocalDateTime MAINTENANT = PROPOSE_LE.plusDays(4);

    private final InMemoryDemandeStore demandes = new InMemoryDemandeStore();
    private final InMemoryDevisStore devis = new InMemoryDevisStore();
    private final InMemorySequestreStore sequestres = new InMemorySequestreStore();
    private final RecordingNotificationPort notifications = new RecordingNotificationPort();

    @Test
    @DisplayName("le client accepte : devis ACCEPTE daté par l'horloge, et seul le prestataire est notifié")
    void leClientAccepte() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose());

        Devis accepte = service(MAINTENANT).execute(new Command(DEVIS, CLIENT));

        assertThat(accepte.getStatut()).isEqualTo(StatutDevis.ACCEPTE);
        assertThat(accepte.getClotureLe()).isEqualTo(MAINTENANT);
        assertThat(accepte.getMontantXof()).isEqualTo(25_000);
        assertThat(devis.clotures()).containsExactly(accepte);
        assertThat(devis.findById(DEVIS)).contains(accepte);
        assertThat(notifications.envoyees()).containsExactly(new Notification(PRESTATAIRE, "Devis accepté",
            "Votre devis de 25 000 FCFA a été accepté pour : Fuite sous l'évier"));
    }

    @Test
    @DisplayName("l'acceptation ouvre le séquestre de la demande, en attente de paiement, au montant du devis accepté (#5)")
    void ouvreLeSequestre() {
        demandes.existe(demande(StatutDemande.EN_COURS));
        devis.existe(devisPropose());

        service(MAINTENANT).execute(new Command(DEVIS, CLIENT));

        assertThat(sequestres.ouvertures()).singleElement().satisfies(ouvert -> {
            assertThat(ouvert.getId()).isNotNull();
            assertThat(ouvert.getStatut()).isEqualTo(StatutSequestre.PENDING);
            assertThat(ouvert.getDemandeId()).isEqualTo(DEMANDE);
            assertThat(ouvert.getDevisId()).isEqualTo(DEVIS);
            assertThat(ouvert.getClientId()).isEqualTo(CLIENT);
            assertThat(ouvert.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(ouvert.getMontantXof()).isEqualTo(25_000);
            assertThat(ouvert.getCreeLe()).isEqualTo(MAINTENANT);
            assertThat(ouvert.getEncaisseLe()).isNull();
        });
    }

    @Test
    @DisplayName("aucune notification si le séquestre ne peut pas s'ouvrir : l'acceptation entière est annulée")
    void pasDeNotificationSiLeSequestreEchoue() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose());
        sequestres.existe(Sequestre.builder().id(UUID.randomUUID()).demandeId(DEMANDE).devisId(UUID.randomUUID())
            .clientId(CLIENT).prestataireId(PRESTATAIRE).montantXof(1).statut(StatutSequestre.PENDING)
            .creeLe(PROPOSE_LE).build());

        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, CLIENT)))
            .isInstanceOf(ConflitSequestreException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("devis introuvable et devis d'une demande étrangère : même refus, pour ne rien révéler (IDOR)")
    void introuvableOuEtranger() {
        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, CLIENT)))
            .isInstanceOf(AccesDevisRefuseException.class)
            .hasMessage("Devis inaccessible");

        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose());
        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, INTRUS)))
            .isInstanceOf(AccesDevisRefuseException.class)
            .hasMessage("Devis inaccessible");
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("le prestataire ne peut pas accepter son propre devis")
    void prestataireRefuse() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose());

        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, PRESTATAIRE)))
            .isInstanceOf(AccesDevisRefuseException.class);
        assertRienNEstEcritNiNotifie();
        assertThat(devis.findById(DEVIS)).get().extracting(Devis::getStatut).isEqualTo(StatutDevis.PROPOSE);
    }

    @ParameterizedTest(name = "devis {0}")
    @EnumSource(value = StatutDevis.class, names = {"ACCEPTE", "REFUSE", "REMPLACE"})
    @DisplayName("un devis qui n'est plus en attente ne peut pas être accepté")
    void devisNonPropose(StatutDevis statut) {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose().toBuilder().statut(statut).clotureLe(PROPOSE_LE.plusDays(1)).build());

        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, CLIENT)))
            .isInstanceOf(ConflitDevisException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("un devis expiré ne peut plus être accepté : l'horloge injectée fait foi")
    void devisExpire() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose());

        assertThatThrownBy(() -> service(PROPOSE_LE.plusDays(30)).execute(new Command(DEVIS, CLIENT)))
            .isInstanceOf(ConflitDevisException.class)
            .hasMessageContaining("expiré");
        assertRienNEstEcritNiNotifie();
    }

    @ParameterizedTest(name = "demande {0}")
    @EnumSource(value = StatutDemande.class, names = {"TERMINEE", "ANNULEE"})
    @DisplayName("un devis d'une demande terminée ou annulée ne peut plus être accepté")
    void demandeFermee(StatutDemande statut) {
        demandes.existe(demande(statut));
        devis.existe(devisPropose());

        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, CLIENT)))
            .isInstanceOf(ConflitDevisException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("aucune notification si le devis a été clos entre-temps (remplacé ou refusé en parallèle)")
    void pasDeNotificationSiLaClotureEchoue() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose());
        devis.echouerALaProchaineCloture(new ConflitDevisException("le devis vient d'être remplacé"));

        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, CLIENT)))
            .isInstanceOf(ConflitDevisException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("un devis sans demande est une incohérence de données : erreur franche, pas un refus d'accès")
    void devisSansDemande() {
        devis.existe(devisPropose());

        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, CLIENT)))
            .isInstanceOf(IllegalStateException.class);
        assertRienNEstEcritNiNotifie();
    }

    private AccepterDevisService service(LocalDateTime maintenant) {
        Clock horloge = Clock.fixed(maintenant.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        return new AccepterDevisService(demandes, devis, devis, sequestres, notifications, horloge);
    }

    private void assertRienNEstEcritNiNotifie() {
        assertThat(devis.ajouts()).isEmpty();
        assertThat(devis.clotures()).isEmpty();
        assertThat(sequestres.ouvertures()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    private static Devis devisPropose() {
        return Devis.builder()
            .id(DEVIS)
            .demandeId(DEMANDE)
            .prestataireId(PRESTATAIRE)
            .montantXof(25_000)
            .description("Remplacement du siphon")
            .statut(StatutDevis.PROPOSE)
            .proposeLe(PROPOSE_LE)
            .expireLe(PROPOSE_LE.plusDays(30))
            .build();
    }

    private static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(statut)
            .build();
    }
}
