package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.EscaladerLitigeUseCase;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.ActeurLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Escalade d'un litige (#9) : les règles (qui, quand) sont celles du domaine ; ici, l'enregistrement conditionnel et
 * les notifications : l'autre partie, et chaque administrateur actif, qui doit désormais intervenir.
 */
class EscaladerLitigeServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID TIERS = UUID.fromString("99999999-0000-0000-0000-000000000003");
    private static final UUID ADMIN_1 = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final UUID ADMIN_2 = UUID.fromString("adadadad-0000-0000-0000-000000000002");
    private static final UUID ADMIN_INACTIF = UUID.fromString("adadadad-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID LITIGE = UUID.fromString("11111111-0000-0000-0000-000000000005");
    private static final LocalDateTime OUVERT_LE = LocalDateTime.of(2026, 12, 20, 9, 0);

    private InMemoryDemandeStore demandes;
    private InMemoryLitigeStore litiges;
    private InMemoryUserStore users;
    private RecordingNotificationPort notifications;
    private HorlogeDeTest horloge;
    private EscaladerLitigeService service;
    private Demande demande;
    private Litige ouvert;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        litiges = new InMemoryLitigeStore();
        users = new InMemoryUserStore();
        notifications = new RecordingNotificationPort();
        horloge = new HorlogeDeTest(OUVERT_LE.plusHours(1));
        service = new EscaladerLitigeService(litiges, demandes, litiges, users, notifications, horloge);

        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        users.existe(Utilisateurs.admin(ADMIN_1));
        users.existe(Utilisateurs.admin(ADMIN_2));
        users.existe(Utilisateurs.admin(ADMIN_INACTIF).toBuilder().actif(false).build());
        demande = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, OUVERT_LE.minusDays(1));
        demandes.existe(demande);
        ouvert = Litiges.ouvert(LITIGE, demande, CLIENT, OUVERT_LE);
        litiges.existe(ouvert);
    }

    @Test
    @DisplayName("la partie mise en cause saisit le médiateur : enregistré, l'auteur et chaque administrateur actif sont notifiés")
    void versMediation() {
        Litige apres = service.execute(new EscaladerLitigeUseCase.Command(LITIGE, PRESTATAIRE));

        assertThat(apres.getStatut()).isEqualTo(StatutLitige.MEDIATION);
        assertThat(apres.getMediationLe()).isEqualTo(OUVERT_LE.plusHours(1));
        assertThat(apres.getMediationDemandeePar()).isEqualTo(ActeurLitige.DEFENDEUR);
        assertThat(litiges.enregistrements()).containsExactly(apres);
        assertThat(notifications.envoyees()).containsExactly(
            new Notification(CLIENT, "Médiation demandée",
                "Un médiateur de Kartier est saisi du litige sur la demande « Chauffe-eau qui fuit »."),
            new Notification(ADMIN_1, "Litige à concilier",
                "Médiation demandée sur la demande « Chauffe-eau qui fuit » (litige " + LITIGE + ")."),
            new Notification(ADMIN_2, "Litige à concilier",
                "Médiation demandée sur la demande « Chauffe-eau qui fuit » (litige " + LITIGE + ")."));
    }

    @Test
    @DisplayName("l'auteur demande l'arbitrage après 72 h de médiation : la partie mise en cause et les administrateurs sont notifiés")
    void versArbitrage() {
        litiges.modifieEnBase(Litiges.enMediation(ouvert, OUVERT_LE.plusDays(1)));
        horloge.regler(OUVERT_LE.plusDays(4));

        Litige apres = service.execute(new EscaladerLitigeUseCase.Command(LITIGE, CLIENT));

        assertThat(apres.getStatut()).isEqualTo(StatutLitige.ARBITRATION);
        assertThat(apres.getArbitrageDemandePar()).isEqualTo(ActeurLitige.AUTEUR);
        assertThat(notifications.envoyees()).containsExactly(
            new Notification(PRESTATAIRE, "Arbitrage demandé",
                "Le litige sur la demande « Chauffe-eau qui fuit » sera tranché par un administrateur de Kartier."),
            new Notification(ADMIN_1, "Litige à trancher",
                "Arbitrage demandé sur la demande « Chauffe-eau qui fuit » (litige " + LITIGE + ")."),
            new Notification(ADMIN_2, "Litige à trancher",
                "Arbitrage demandé sur la demande « Chauffe-eau qui fuit » (litige " + LITIGE + ")."));
    }

    @Test
    @DisplayName("délai non écoulé (l'auteur avant 48 h) : 409, rien n'est écrit ni notifié")
    void delaiNonEcoule() {
        assertThatThrownBy(() -> service.execute(new EscaladerLitigeUseCase.Command(LITIGE, CLIENT)))
            .isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.DELAI_NON_ECOULE);
        assertThat(litiges.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("tiers ou litige inexistant : même refus (403)")
    void inaccessible() {
        assertThatThrownBy(() -> service.execute(new EscaladerLitigeUseCase.Command(LITIGE, TIERS)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Litige inaccessible");
        assertThatThrownBy(() -> service.execute(new EscaladerLitigeUseCase.Command(UUID.randomUUID(), PRESTATAIRE)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Litige inaccessible");
        assertThat(litiges.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("litige modifié entre la lecture et l'écriture : 409, aucune notification")
    void modificationConcurrente() {
        InMemoryLitigeStore base = new InMemoryLitigeStore();
        base.existe(Litiges.retire(ouvert, OUVERT_LE.plusMinutes(30)));
        service = new EscaladerLitigeService(litiges, demandes, base, users, notifications, horloge);

        assertThatThrownBy(() -> service.execute(new EscaladerLitigeUseCase.Command(LITIGE, PRESTATAIRE)))
            .isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.MODIFICATION_CONCURRENTE);
        assertThat(notifications.envoyees()).isEmpty();
    }
}
