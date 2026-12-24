package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryDevisStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.RefuserDevisUseCase.Command;
import com.kartier.domain.exception.AccesDevisRefuseException;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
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

/** Refus d'un devis par le client de la demande (#49) : le devis est clos, le prestataire est notifié. */
class RefuserDevisServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID DEVIS = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID INTRUS = UUID.randomUUID();
    private static final LocalDateTime PROPOSE_LE = LocalDateTime.of(2026, 12, 20, 8, 0);
    private static final LocalDateTime MAINTENANT = PROPOSE_LE.plusDays(4);

    private final InMemoryDemandeStore demandes = new InMemoryDemandeStore();
    private final InMemoryDevisStore devis = new InMemoryDevisStore();
    private final RecordingNotificationPort notifications = new RecordingNotificationPort();

    @Test
    @DisplayName("le client refuse : devis REFUSE daté par l'horloge, et seul le prestataire est notifié")
    void leClientRefuse() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose());

        Devis refuse = service(MAINTENANT).execute(new Command(DEVIS, CLIENT));

        assertThat(refuse.getStatut()).isEqualTo(StatutDevis.REFUSE);
        assertThat(refuse.getClotureLe()).isEqualTo(MAINTENANT);
        assertThat(devis.clotures()).containsExactly(refuse);
        assertThat(devis.findActifByDemandeId(DEMANDE)).isEmpty();
        assertThat(notifications.envoyees()).containsExactly(new Notification(PRESTATAIRE, "Devis refusé",
            "Votre devis de 25 000 FCFA a été refusé pour : Fuite sous l'évier"));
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
    @DisplayName("le prestataire ne peut pas refuser à la place du client")
    void prestataireRefuse() {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose());

        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, PRESTATAIRE)))
            .isInstanceOf(AccesDevisRefuseException.class);
        assertRienNEstEcritNiNotifie();
    }

    @ParameterizedTest(name = "devis {0}")
    @EnumSource(value = StatutDevis.class, names = {"ACCEPTE", "REFUSE", "REMPLACE"})
    @DisplayName("un devis qui n'est plus en attente ne peut pas être refusé (un devis accepté n'est plus modifiable)")
    void devisNonPropose(StatutDevis statut) {
        demandes.existe(demande(StatutDemande.OUVERTE));
        devis.existe(devisPropose().toBuilder().statut(statut).clotureLe(PROPOSE_LE.plusDays(1)).build());

        assertThatThrownBy(() -> service(MAINTENANT).execute(new Command(DEVIS, CLIENT)))
            .isInstanceOf(ConflitDevisException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("un devis expiré, ou d'une demande annulée, peut encore être refusé")
    void refusTardif() {
        demandes.existe(demande(StatutDemande.ANNULEE));
        devis.existe(devisPropose());

        Devis refuse = service(PROPOSE_LE.plusDays(45)).execute(new Command(DEVIS, CLIENT));

        assertThat(refuse.getStatut()).isEqualTo(StatutDevis.REFUSE);
    }

    @Test
    @DisplayName("aucune notification si le devis a été clos entre-temps")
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

    private RefuserDevisService service(LocalDateTime maintenant) {
        Clock horloge = Clock.fixed(maintenant.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        return new RefuserDevisService(demandes, devis, devis, notifications, horloge);
    }

    private void assertRienNEstEcritNiNotifie() {
        assertThat(devis.ajouts()).isEmpty();
        assertThat(devis.clotures()).isEmpty();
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
