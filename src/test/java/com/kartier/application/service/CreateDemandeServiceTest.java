package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.CreateDemandeUseCase.Command;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CreateDemandeServiceTest {

    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();

    private InMemoryDemandeStore demandes;
    private RecordingNotificationPort notifications;
    private CreateDemandeService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        notifications = new RecordingNotificationPort();
        service = new CreateDemandeService(demandes, notifications);
    }

    @Test
    @DisplayName("la demande est enregistrée au statut OUVERTE avec les données de la commande")
    void enregistreLaDemandeOuverte() {
        Demande creee = service.execute(commande(PRESTATAIRE));

        assertThat(creee.getId()).isNotNull();
        assertThat(demandes.sauvegardes()).singleElement().satisfies(d -> {
            assertThat(d.getClientId()).isEqualTo(CLIENT);
            assertThat(d.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(d.getCategorie()).isEqualTo(CategorieService.PLOMBERIE);
            assertThat(d.getTitre()).isEqualTo("Fuite sous l'évier");
            assertThat(d.getDescription()).isEqualTo("L'eau coule depuis ce matin");
            assertThat(d.getAdresse()).isEqualTo("Cocody, Abidjan");
            assertThat(d.getLatitude()).isEqualTo(5.35);
            assertThat(d.getLongitude()).isEqualTo(-3.98);
            assertThat(d.getStatut()).isEqualTo(StatutDemande.OUVERTE);
        });
    }

    @Test
    @DisplayName("le prestataire visé reçoit une notification « Nouvelle demande »")
    void notifieLePrestataire() {
        service.execute(commande(PRESTATAIRE));

        assertThat(notifications.envoyees()).containsExactly(new Notification(
            PRESTATAIRE,
            "Nouvelle demande",
            "Vous avez reçu une nouvelle demande : Fuite sous l'évier"));
    }

    @Test
    @DisplayName("aucune notification quand la demande ne vise aucun prestataire")
    void pasDeNotificationSansPrestataire() {
        service.execute(commande(null));

        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("aucune notification quand l'enregistrement de la demande échoue")
    void pasDeNotificationSiLEnregistrementEchoue() {
        demandes.echouerAuProchainSave(new IllegalStateException("base indisponible"));

        assertThatThrownBy(() -> service.execute(commande(PRESTATAIRE)))
            .isInstanceOf(IllegalStateException.class);
        assertThat(notifications.envoyees()).isEmpty();
    }

    private static Command commande(UUID prestataireId) {
        return new Command(
            CLIENT,
            prestataireId,
            CategorieService.PLOMBERIE,
            "Fuite sous l'évier",
            "L'eau coule depuis ce matin",
            "Cocody, Abidjan",
            5.35,
            -3.98);
    }
}
