package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Litiges;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ResoudreLitigeUseCase;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.LitigeIntrouvableException;
import com.kartier.domain.exception.LitigeInvalideException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.DecisionLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Décision d'un administrateur sur un litige (#9). Le rôle du jeton ne suffit pas : l'administrateur est vérifié en
 * base, actif (#29). Les deux parties sont notifiées de la décision.
 */
class ResoudreLitigeServiceTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final UUID ADMIN_INACTIF = UUID.fromString("adadadad-0000-0000-0000-000000000002");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID LITIGE = UUID.fromString("11111111-0000-0000-0000-000000000005");
    private static final LocalDateTime OUVERT_LE = LocalDateTime.of(2026, 12, 20, 9, 0);
    private static final LocalDateTime MAINTENANT = OUVERT_LE.plusDays(6);

    private InMemoryUserStore users;
    private InMemoryDemandeStore demandes;
    private InMemoryLitigeStore litiges;
    private RecordingNotificationPort notifications;
    private ResoudreLitigeService service;
    private Litige enArbitrage;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        demandes = new InMemoryDemandeStore();
        litiges = new InMemoryLitigeStore();
        notifications = new RecordingNotificationPort();
        service = new ResoudreLitigeService(users, litiges, demandes, litiges, notifications, new HorlogeDeTest(MAINTENANT));

        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.admin(ADMIN_INACTIF).toBuilder().actif(false).build());
        Demande demande = Litiges.demande(DEMANDE, CLIENT, PRESTATAIRE, StatutDemande.TERMINEE, OUVERT_LE.minusDays(1));
        demandes.existe(demande);
        enArbitrage = Litiges.enArbitrage(Litiges.enMediation(Litiges.ouvert(LITIGE, demande, CLIENT, OUVERT_LE),
            OUVERT_LE.plusHours(1)), OUVERT_LE.plusDays(5));
        litiges.existe(enArbitrage);
    }

    @Test
    @DisplayName("arbitrage, torts partagés : décision enregistrée, datée par l'horloge, les deux parties notifiées")
    void partage() {
        Litige tranche = service.execute(commande(ADMIN, BeneficiaireDecision.PARTAGE, 40));

        assertThat(tranche.getStatut()).isEqualTo(StatutLitige.RESOLVED);
        assertThat(tranche.getDecision()).contains(new DecisionLitige(BeneficiaireDecision.PARTAGE, 40, Litiges.MOTIVATION,
            ADMIN, MAINTENANT));
        assertThat(litiges.enregistrements()).containsExactly(tranche);
        String message = "Décision sur le litige de la demande « Chauffe-eau qui fuit » : torts partagés, 40 % pour le prestataire.";
        assertThat(notifications.envoyees()).containsExactly(
            new Notification(CLIENT, "Litige tranché", message),
            new Notification(PRESTATAIRE, "Litige tranché", message));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"CLIENT, en faveur du client", "PRESTATAIRE, en faveur du prestataire"})
    @DisplayName("décision entière : le bénéficiaire est dit aux deux parties")
    void decisionEntiere(BeneficiaireDecision enFaveurDe, String libelle) {
        service.execute(commande(ADMIN, enFaveurDe, null));

        assertThat(notifications.envoyees()).extracting(Notification::message)
            .containsOnly("Décision sur le litige de la demande « Chauffe-eau qui fuit » : " + libelle + ".");
    }

    @Test
    @DisplayName("en médiation : l'administrateur enregistre l'accord des parties")
    void accordEnMediation() {
        litiges.modifieEnBase(Litiges.enMediation(Litiges.ouvert(LITIGE, demandes.findById(DEMANDE).orElseThrow(), CLIENT,
            OUVERT_LE), OUVERT_LE.plusHours(1)));

        Litige tranche = service.execute(commande(ADMIN, BeneficiaireDecision.PRESTATAIRE, null));

        assertThat(tranche.etapeDeLaDecision()).contains(StatutLitige.MEDIATION);
    }

    @ParameterizedTest(name = "compte {0}")
    @ValueSource(strings = {
        "cccccccc-0000-0000-0000-000000000001",
        "aaaaaaaa-0000-0000-0000-000000000002",
        "adadadad-0000-0000-0000-000000000002",
        "99999999-0000-0000-0000-000000000009",
    })
    @DisplayName("client, prestataire, administrateur désactivé ou compte inconnu : 403, rien n'est écrit")
    void reserveAuxAdministrateursActifs(String compte) {
        assertThatThrownBy(() -> service.execute(commande(UUID.fromString(compte), BeneficiaireDecision.CLIENT, null)))
            .isInstanceOf(AccesLitigeRefuseException.class)
            .hasMessage("Réservé aux administrateurs");
        assertThat(litiges.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("litige inexistant : 404 pour un administrateur")
    void introuvable() {
        assertThatThrownBy(() -> service.execute(new ResoudreLitigeUseCase.Command(UUID.randomUUID(), ADMIN,
            BeneficiaireDecision.CLIENT, null, Litiges.MOTIVATION)))
            .isInstanceOf(LitigeIntrouvableException.class);
    }

    @Test
    @DisplayName("litige au stade du signalement : 409 ; décision invalide : 400 ; rien n'est écrit ni notifié")
    void refus() {
        litiges.modifieEnBase(Litiges.ouvert(LITIGE, demandes.findById(DEMANDE).orElseThrow(), CLIENT, OUVERT_LE));
        assertThatThrownBy(() -> service.execute(commande(ADMIN, BeneficiaireDecision.CLIENT, null)))
            .isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.TRANSITION_IMPOSSIBLE);

        litiges.modifieEnBase(enArbitrage);
        assertThatThrownBy(() -> service.execute(commande(ADMIN, BeneficiaireDecision.PARTAGE, null)))
            .isInstanceOf(LitigeInvalideException.class);

        assertThat(litiges.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    private static ResoudreLitigeUseCase.Command commande(UUID admin, BeneficiaireDecision enFaveurDe, Integer part) {
        return new ResoudreLitigeUseCase.Command(LITIGE, admin, enFaveurDe, part, Litiges.MOTIVATION);
    }
}
