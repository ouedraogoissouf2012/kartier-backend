package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase.Command;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Caractérise le comportement de notification du changement de statut.
 * Le contrôle de propriété et les transitions autorisées relèvent de l'issue #21
 * et ne sont volontairement pas figés ici.
 */
class UpdateDemandeStatutServiceTest {

    private static final UUID DEMANDE = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final LocalDateTime CREEE_LE = LocalDateTime.of(2026, 3, 1, 10, 0);

    private InMemoryDemandeStore demandes;
    private RecordingNotificationPort notifications;
    private UpdateDemandeStatutService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        notifications = new RecordingNotificationPort();
        service = new UpdateDemandeStatutService(demandes, demandes, notifications);
    }

    @ParameterizedTest(name = "{0} → « {1} »")
    @CsvSource({
        "EN_COURS, Demande acceptée",
        "ANNULEE,  Demande refusée",
        "TERMINEE, Demande terminée",
        "OUVERTE,  Demande mise à jour",
    })
    @DisplayName("le client reçoit une notification dont le titre dépend du nouveau statut")
    void notifieLeClientSelonLeStatut(StatutDemande nouveauStatut, String titreAttendu) {
        demandes.existe(demande(CLIENT));

        service.execute(new Command(DEMANDE, PRESTATAIRE, nouveauStatut));

        assertThat(notifications.envoyees()).containsExactly(new Notification(
            CLIENT,
            titreAttendu,
            titreAttendu + " : Fuite sous l'évier"));
    }

    @Test
    @DisplayName("seul le statut change, les autres données de la demande sont conservées")
    void conserveLesDonneesDeLaDemande() {
        demandes.existe(demande(CLIENT));

        Demande modifiee = service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.EN_COURS));

        assertThat(modifiee.getStatut()).isEqualTo(StatutDemande.EN_COURS);
        assertThat(modifiee)
            .usingRecursiveComparison()
            .ignoringFields("statut")
            .isEqualTo(demande(CLIENT));
    }

    @Test
    @DisplayName("aucune notification quand la demande n'a pas de client")
    void pasDeNotificationSansClient() {
        demandes.existe(demande(null));

        service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.EN_COURS));

        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("une demande introuvable est refusée sans notification")
    void demandeIntrouvable() {
        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.EN_COURS)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Demande introuvable");
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("aucune notification quand l'enregistrement du nouveau statut échoue")
    void pasDeNotificationSiLEnregistrementEchoue() {
        demandes.existe(demande(CLIENT));
        demandes.echouerAuProchainSave(new IllegalStateException("base indisponible"));

        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, PRESTATAIRE, StatutDemande.TERMINEE)))
            .isInstanceOf(IllegalStateException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    private static Demande demande(UUID clientId) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(clientId)
            .clientNom("Awa Koné")
            .prestataireId(PRESTATAIRE)
            .prestataireNom("Yao Kouassi")
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .description("L'eau coule depuis ce matin")
            .adresse("Cocody, Abidjan")
            .latitude(5.35)
            .longitude(-3.98)
            .statut(StatutDemande.OUVERTE)
            .createdAt(CREEE_LE)
            .build();
    }
}
