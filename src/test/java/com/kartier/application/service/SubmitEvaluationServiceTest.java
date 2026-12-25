package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.fake.InMemoryProfileStore.Revelation;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.port.in.SubmitEvaluationUseCase.Command;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.exception.ConflitEvaluationException.Motif;
import com.kartier.domain.exception.DemandeIntrouvableException;
import com.kartier.domain.exception.EvaluationInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutRevue;
import com.kartier.domain.model.VueRevue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Soumission d'une note en double aveugle (#7) sur une demande terminée, par l'un de ses participants (#25).
 * L'heure vient de l'horloge injectée ; la demande est verrouillée pendant la soumission.
 */
class SubmitEvaluationServiceTest {

    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID INTRUS = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");

    private static final LocalDateTime CLOTURE = LocalDateTime.of(2026, 12, 20, 10, 0);
    private static final LocalDateTime ECHEANCE = LocalDateTime.of(2026, 12, 23, 10, 0);
    private static final LocalDateTime PENDANT = LocalDateTime.of(2026, 12, 21, 8, 0);
    private static final LocalDateTime SECONDE_NOTE = LocalDateTime.of(2026, 12, 22, 18, 30);

    private InMemoryDemandeStore demandes;
    private InMemoryProfileStore evaluations;
    private RecordingNotificationPort notifications;
    private HorlogeDeTest horloge;
    private SubmitEvaluationService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandeStore();
        evaluations = new InMemoryProfileStore();
        notifications = new RecordingNotificationPort();
        horloge = new HorlogeDeTest(PENDANT);
        service = new SubmitEvaluationService(demandes, evaluations, evaluations, notifications, horloge);
        demandes.existe(demande(StatutDemande.TERMINEE));
    }

    @Test
    @DisplayName("première note, du client : enregistrée pour le prestataire, révélation prévue à l'échéance, personne n'est prévenu")
    void premiereNoteDuClient() {
        VueRevue vue = service.execute(new Command(DEMANDE, CLIENT, 4, "Travail soigné"));

        Evaluation enregistree = evaluations.enregistrees().get(0);
        assertThat(evaluations.enregistrees()).hasSize(1);
        assertThat(enregistree.getDemandeId()).isEqualTo(DEMANDE);
        assertThat(enregistree.getEvaluateurId()).isEqualTo(CLIENT);
        assertThat(enregistree.getEvalueId()).isEqualTo(PRESTATAIRE);
        assertThat(enregistree.getNote()).isEqualTo(4);
        assertThat(enregistree.getCommentaire()).isEqualTo("Travail soigné");
        assertThat(enregistree.getCreatedAt()).isEqualTo(PENDANT);
        assertThat(enregistree.getRevealedAt()).isEqualTo(ECHEANCE);
        assertThat(evaluations.revelations()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();

        assertThat(vue.demandeId()).isEqualTo(DEMANDE);
        assertThat(vue.role()).isEqualTo(ParticipantDemande.CLIENT);
        assertThat(vue.statut()).isEqualTo(StatutRevue.EN_ATTENTE);
        assertThat(vue.echeance()).isEqualTo(ECHEANCE);
        assertThat(vue.noteDonnee()).isEqualTo(enregistree);
        assertThat(vue.noteRecue()).isNull();
    }

    @Test
    @DisplayName("première note, du prestataire : il évalue le client")
    void premiereNoteDuPrestataire() {
        VueRevue vue = service.execute(new Command(DEMANDE, PRESTATAIRE, 2, null));

        assertThat(evaluations.enregistrees()).singleElement().satisfies(e -> {
            assertThat(e.getEvaluateurId()).isEqualTo(PRESTATAIRE);
            assertThat(e.getEvalueId()).isEqualTo(CLIENT);
            assertThat(e.getRevealedAt()).isEqualTo(ECHEANCE);
        });
        assertThat(vue.role()).isEqualTo(ParticipantDemande.PRESTATAIRE);
        assertThat(vue.statut()).isEqualTo(StatutRevue.EN_ATTENTE);
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("la demande est chargée verrouillée : deux soumissions simultanées sur la même demande s'exécutent l'une après l'autre")
    void demandeVerrouillee() {
        service.execute(new Command(DEMANDE, CLIENT, 4, null));

        assertThat(demandes.verrouillees()).containsExactly(DEMANDE);
    }

    @Test
    @DisplayName("seconde note : les deux notes sont révélées à cet instant, l'auteur de la première est prévenu, la réponse montre la note reçue")
    void secondeNote() {
        service.execute(new Command(DEMANDE, PRESTATAIRE, 2, "Client absent au premier rendez-vous"));
        UUID notePrestataire = evaluations.enregistrees().get(0).getId();
        horloge.regler(SECONDE_NOTE);

        VueRevue vue = service.execute(new Command(DEMANDE, CLIENT, 5, "Excellent"));

        assertThat(evaluations.toutes()).hasSize(2).allSatisfy(e -> assertThat(e.getRevealedAt()).isEqualTo(SECONDE_NOTE));
        assertThat(evaluations.revelations()).containsExactly(new Revelation(notePrestataire, SECONDE_NOTE));
        assertThat(notifications.envoyees()).singleElement().satisfies(notification -> {
            assertThat(notification.destinataireId()).isEqualTo(PRESTATAIRE);
            assertThat(notification.titre()).isEqualTo("Évaluations révélées");
            assertThat(notification.message()).contains("Fuite sous l'évier");
        });

        assertThat(vue.role()).isEqualTo(ParticipantDemande.CLIENT);
        assertThat(vue.statut()).isEqualTo(StatutRevue.REVELEE);
        assertThat(vue.noteDonnee().getNote()).isEqualTo(5);
        assertThat(vue.noteDonnee().getEvaluateurId()).isEqualTo(CLIENT);
        assertThat(vue.noteRecue().getId()).isEqualTo(notePrestataire);
        assertThat(vue.noteRecue().getNote()).isEqualTo(2);
        assertThat(vue.noteRecue().getCommentaire()).isEqualTo("Client absent au premier rendez-vous");
        assertThat(vue.noteRecue().getRevealedAt()).isEqualTo(SECONDE_NOTE);
    }

    @Test
    @DisplayName("une seconde avant l'échéance : encore acceptée, d'après l'horloge injectée")
    void justeAvantLEcheance() {
        horloge.regler(ECHEANCE.minusSeconds(1));

        service.execute(new Command(DEMANDE, CLIENT, 3, null));

        assertThat(evaluations.enregistrees()).singleElement()
            .satisfies(e -> assertThat(e.getCreatedAt()).isEqualTo(ECHEANCE.minusSeconds(1)));
    }

    @Test
    @DisplayName("à l'échéance, d'après l'horloge injectée : délai écoulé, rien n'est enregistré")
    void aLEcheance() {
        horloge.regler(ECHEANCE);

        assertConflit(() -> service.execute(new Command(DEMANDE, CLIENT, 3, null)), Motif.DELAI_DEPASSE);
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("demande introuvable : 404, rien n'est enregistré")
    void introuvable() {
        UUID inconnue = UUID.fromString("dddddddd-0000-0000-0000-00000000ffff");

        assertThatThrownBy(() -> service.execute(new Command(inconnue, CLIENT, 4, null)))
            .isInstanceOf(DemandeIntrouvableException.class)
            .hasMessage("Demande introuvable");
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("étranger à la demande : accès refusé, rien n'est enregistré")
    void intrus() {
        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, INTRUS, 1, "faux avis")))
            .isInstanceOf(AccesDemandeRefuseException.class);
        assertRienNEstEcrit();
    }

    @ParameterizedTest(name = "demande {0}")
    @EnumSource(value = StatutDemande.class, names = {"OUVERTE", "EN_COURS", "ANNULEE"})
    @DisplayName("demande non terminée : conflit, rien n'est enregistré")
    void nonTerminee(StatutDemande statut) {
        demandes.existe(demande(statut));

        assertConflit(() -> service.execute(new Command(DEMANDE, CLIENT, 4, null)), Motif.DEMANDE_NON_TERMINEE);
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("double note du même participant : conflit, la première reste intacte")
    void doubleNote() {
        service.execute(new Command(DEMANDE, CLIENT, 4, "première"));
        List<Evaluation> avant = evaluations.toutes();

        assertConflit(() -> service.execute(new Command(DEMANDE, CLIENT, 1, "seconde")), Motif.DEJA_SOUMISE);

        assertThat(evaluations.toutes()).isEqualTo(avant);
        assertThat(evaluations.revelations()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    @Test
    @DisplayName("note invalide : refusée, rien n'est enregistré")
    void noteInvalide() {
        assertThatThrownBy(() -> service.execute(new Command(DEMANDE, CLIENT, 6, null)))
            .isInstanceOf(EvaluationInvalideException.class);
        assertRienNEstEcrit();
    }

    private void assertRienNEstEcrit() {
        assertThat(evaluations.enregistrees()).isEmpty();
        assertThat(evaluations.revelations()).isEmpty();
        assertThat(notifications.envoyees()).isEmpty();
    }

    private static void assertConflit(org.assertj.core.api.ThrowableAssert.ThrowingCallable appel, Motif motif) {
        assertThatThrownBy(appel)
            .isInstanceOfSatisfying(ConflitEvaluationException.class, e -> assertThat(e.getMotif()).isEqualTo(motif));
    }

    private static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(statut)
            .createdAt(CLOTURE.minusDays(2))
            .updatedAt(CLOTURE)
            .build();
    }
}
