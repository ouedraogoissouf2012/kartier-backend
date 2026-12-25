package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.RetirerLitigeUseCase;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Retrait d'un litige par son auteur (#9) : enregistré si le litige n'a pas changé, la partie mise en cause est notifiée. */
class RetirerLitigeServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID TIERS = UUID.fromString("99999999-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID LITIGE = UUID.fromString("11111111-0000-0000-0000-000000000005");
    private static final LocalDateTime OUVERT_LE = LocalDateTime.of(2026, 12, 20, 9, 0);

    private InMemoryDemandeStore demandes;
    private InMemoryLitigeStore litiges;
    private RecordingNotificationPort notifications;
    private RetirerLitigeService service;
    private Litige ouvert;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        litiges = new InMemoryLitigeStore();
        notifications = new RecordingNotificationPort();
        service = new RetirerLitigeService(litiges, demandes, litiges, notifications, new HorlogeDeTest(OUVERT_LE.plusHours(2)));
        Demande demande = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.EN_COURS, OUVERT_LE.minusDays(1));
        demandes.existe(demande);
        ouvert = Litiges.ouvert(LITIGE, demande, PRESTATAIRE, OUVERT_LE);
        litiges.existe(ouvert);
    }

    @Test
    @DisplayName("l'auteur retire son signalement : CLOSED à l'heure de l'horloge, le client mis en cause est notifié")
    void parLAuteur() {
        Litige clos = service.execute(new RetirerLitigeUseCase.Command(LITIGE, PRESTATAIRE));

        assertThat(clos.getStatut()).isEqualTo(StatutLitige.CLOSED);
        assertThat(clos.getClosLe()).isEqualTo(OUVERT_LE.plusHours(2));
        assertThat(litiges.enregistrements()).containsExactly(clos);
        assertThat(notifications.envoyees()).containsExactly(new Notification(CLIENT, "Litige retiré",
            "Le litige ouvert sur la demande « Chauffe-eau qui fuit » a été retiré par son auteur."));
    }

    @Test
    @DisplayName("la partie mise en cause ne retire pas le litige (403) ; un tiers ou un litige inexistant non plus")
    void refusDAcces() {
        assertThatThrownBy(() -> service.execute(new RetirerLitigeUseCase.Command(LITIGE, CLIENT)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessageContaining("auteur");
        assertThatThrownBy(() -> service.execute(new RetirerLitigeUseCase.Command(LITIGE, TIERS)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Litige inaccessible");
        assertThatThrownBy(() -> service.execute(new RetirerLitigeUseCase.Command(UUID.randomUUID(), PRESTATAIRE)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Litige inaccessible");
        assertThat(litiges.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("une fois le médiateur saisi, l'auteur ne retire plus le litige (409)")
    void apresLaMediation() {
        litiges.modifieEnBase(Litiges.enMediation(ouvert, OUVERT_LE.plusHours(1)));

        assertThatThrownBy(() -> service.execute(new RetirerLitigeUseCase.Command(LITIGE, PRESTATAIRE)))
            .isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.TRANSITION_IMPOSSIBLE);
        assertThat(notifications.envoyees()).isEmpty();
    }
}
