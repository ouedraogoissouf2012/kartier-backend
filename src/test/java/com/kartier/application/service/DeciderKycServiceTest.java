package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDossierKycStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.RecordingJournalAccesKyc;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.DeciderKycUseCase.Command;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.exception.DecisionKycInvalideException;
import com.kartier.domain.exception.DossierKycIntrouvableException;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.User;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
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
 * Décision d'un administrateur sur le dossier KYC d'un prestataire (#8) : seul un administrateur actif décide,
 * seul un dossier en attente se décide, un refus exige un motif ; le prestataire est notifié et la décision est
 * journalisée. La décision ne touche pas au statut « vérifié » du compte (indépendant jusqu'à #38).
 */
class DeciderKycServiceTest {

    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID AUTRE_PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000022");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 24, 10, 0);

    private InMemoryUserStore users;
    private InMemoryDossierKycStore dossiers;
    private RecordingNotificationPort notifications;
    private RecordingJournalAccesKyc journal;
    private DeciderKycService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        dossiers = new InMemoryDossierKycStore();
        notifications = new RecordingNotificationPort();
        journal = new RecordingJournalAccesKyc();
        Clock horloge = Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new DeciderKycService(users, dossiers, dossiers, notifications, journal, horloge);
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().verifie(false).build());
        users.existe(Utilisateurs.prestataire(AUTRE_PRESTATAIRE));
        users.existe(Utilisateurs.client(CLIENT));
    }

    @Test
    @DisplayName("validation : APPROVED enregistré depuis PENDING, prestataire notifié, décision journalisée")
    void validation() {
        dossiers.existe(enAttente());

        DossierKyc valide = service.execute(new Command(ADMIN, PRESTATAIRE, StatutKyc.APPROVED, null));

        assertThat(valide.getStatut()).isEqualTo(StatutKyc.APPROVED);
        assertThat(valide.getDecidePar()).isEqualTo(ADMIN);
        assertThat(valide.getDecideLe()).isEqualTo(MAINTENANT);
        assertThat(dossiers.enregistrements()).containsExactly(valide);
        assertThat(notifications.envoyees()).containsExactly(new Notification(PRESTATAIRE, "Identité vérifiée",
            "Votre pièce d'identité a été validée par l'équipe Kartier."));
        assertThat(journal.decisions()).containsExactly(
            new RecordingJournalAccesKyc.Decision(ADMIN, PRESTATAIRE, StatutKyc.APPROVED));
    }

    @Test
    @DisplayName("la validation ne touche pas au compte : « vérifié » reste tel quel (décision #8, à revoir avec #38)")
    void validationNeModifiePasLeCompte() {
        dossiers.existe(enAttente());

        service.execute(new Command(ADMIN, PRESTATAIRE, StatutKyc.APPROVED, null));

        assertThat(users.misesAJour()).isEmpty();
        assertThat(users.findById(PRESTATAIRE)).get().extracting(User::isVerifie).isEqualTo(false);
    }

    @Test
    @DisplayName("refus : REJECTED avec le motif, le prestataire reçoit le motif et sait qu'il peut soumettre à nouveau")
    void refus() {
        dossiers.existe(enAttente());

        DossierKyc refuse = service.execute(new Command(ADMIN, PRESTATAIRE, StatutKyc.REJECTED, "Photo floue"));

        assertThat(refuse.getStatut()).isEqualTo(StatutKyc.REJECTED);
        assertThat(refuse.getMotifRefus()).isEqualTo("Photo floue");
        assertThat(refuse.getCleDocument()).as("document conservé jusqu'à la resoumission").isEqualTo(CLE);
        assertThat(notifications.envoyees()).containsExactly(new Notification(PRESTATAIRE, "Pièce d'identité refusée",
            "Votre pièce d'identité a été refusée. Motif : Photo floue. Vous pouvez en soumettre une nouvelle."));
        assertThat(journal.decisions()).containsExactly(
            new RecordingJournalAccesKyc.Decision(ADMIN, PRESTATAIRE, StatutKyc.REJECTED));
    }

    @Test
    @DisplayName("un motif de longueur maximale tient dans la notification")
    void motifMaximalDansLaNotification() {
        dossiers.existe(enAttente());
        String motif = "m".repeat(DossierKyc.MOTIF_LONGUEUR_MAX);

        service.execute(new Command(ADMIN, PRESTATAIRE, StatutKyc.REJECTED, motif));

        assertThat(notifications.envoyees()).singleElement()
            .satisfies(n -> assertThat(n.message()).contains(motif));
    }

    @Test
    @DisplayName("refus sans motif : refusé (400), rien n'est écrit, notifié ni journalisé")
    void refusSansMotif() {
        dossiers.existe(enAttente());

        assertThatThrownBy(() -> service.execute(new Command(ADMIN, PRESTATAIRE, StatutKyc.REJECTED, " ")))
            .isInstanceOf(DecisionKycInvalideException.class);
        assertRienNEstEcritNiNotifie();
    }

    @ParameterizedTest(name = "dossier {0}")
    @EnumSource(value = StatutKyc.class, names = {"APPROVED", "REJECTED"})
    @DisplayName("dossier déjà décidé : refusé (409), rien n'est écrit ni notifié")
    void dossierDejaDecide(StatutKyc statut) {
        dossiers.existe(enAttente().toBuilder().statut(statut).decideLe(MAINTENANT.minusDays(1)).decidePar(ADMIN)
            .motifRefus(statut == StatutKyc.REJECTED ? "Illisible" : null).build());

        assertThatThrownBy(() -> service.execute(new Command(ADMIN, PRESTATAIRE, StatutKyc.APPROVED, null)))
            .isInstanceOf(ConflitKycException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("prestataire sans dossier (rien soumis) : 404")
    void aucunDossier() {
        assertThatThrownBy(() -> service.execute(new Command(ADMIN, PRESTATAIRE, StatutKyc.APPROVED, null)))
            .isInstanceOf(DossierKycIntrouvableException.class)
            .hasMessage("Aucune pièce d'identité soumise par cet utilisateur");
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("un prestataire ne décide pas, même de son propre dossier : refusé (403)")
    void prestataireRefuse() {
        dossiers.existe(enAttente());

        assertThatThrownBy(() -> service.execute(new Command(PRESTATAIRE, PRESTATAIRE, StatutKyc.APPROVED, null)))
            .isInstanceOf(AccesKycRefuseException.class)
            .hasMessage("Réservé aux administrateurs");
        assertThatThrownBy(() -> service.execute(new Command(AUTRE_PRESTATAIRE, PRESTATAIRE, StatutKyc.APPROVED, null)))
            .isInstanceOf(AccesKycRefuseException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("un client ou un compte inconnu ne décide pas : refusé (403)")
    void clientOuInconnuRefuse() {
        dossiers.existe(enAttente());

        assertThatThrownBy(() -> service.execute(new Command(CLIENT, PRESTATAIRE, StatutKyc.REJECTED, "Faux")))
            .isInstanceOf(AccesKycRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Command(UUID.randomUUID(), PRESTATAIRE, StatutKyc.APPROVED, null)))
            .isInstanceOf(AccesKycRefuseException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("administrateur désactivé (jeton encore valide, #29) : refusé (403)")
    void adminDesactive() {
        dossiers.existe(enAttente());
        users.existe(Utilisateurs.admin(ADMIN).toBuilder().actif(false).build());

        assertThatThrownBy(() -> service.execute(new Command(ADMIN, PRESTATAIRE, StatutKyc.APPROVED, null)))
            .isInstanceOf(AccesKycRefuseException.class);
        assertRienNEstEcritNiNotifie();
    }

    @Test
    @DisplayName("modification concurrente (autre administrateur) : l'erreur remonte, aucune notification ni journal")
    void modificationConcurrente() {
        dossiers.existe(enAttente());
        dossiers.echouerAuProchainEnregistrement(new ConflitKycException("le dossier vient d'être modifié"));

        assertThatThrownBy(() -> service.execute(new Command(ADMIN, PRESTATAIRE, StatutKyc.APPROVED, null)))
            .isInstanceOf(ConflitKycException.class);
        assertThat(notifications.envoyees()).isEmpty();
        assertThat(journal.decisions()).isEmpty();
    }

    private void assertRienNEstEcritNiNotifie() {
        assertThat(dossiers.enregistrements()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
        assertThat(journal.decisions()).isEmpty();
    }

    private static DossierKyc enAttente() {
        return DossierKyc.builder()
            .prestataireId(PRESTATAIRE)
            .statut(StatutKyc.PENDING)
            .cleDocument(CLE)
            .typeDocument(TypeDocumentKyc.PNG)
            .soumisLe(MAINTENANT.minusDays(1))
            .build();
    }
}
