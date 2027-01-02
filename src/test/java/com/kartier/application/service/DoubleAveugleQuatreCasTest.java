package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryBilanLitiges;
import com.kartier.application.fake.InMemoryCertificationStore;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryLitigeStore;
import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.GetRevueDemandeUseCase;
import com.kartier.application.port.in.SubmitEvaluationUseCase;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.PrestataireProfile;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.VueRevue;
import com.kartier.domain.model.trustscore.MetriqueTrustScore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Les quatre cas de #7 — aucune note, client seul, prestataire seul, les deux — joués sur les vrais use cases
 * (soumission, revue, profil, Trust Score) et les substituts en mémoire, partagés comme le serait la base : ce
 * que chaque partie, le profil public et le Trust Score voient avant l'échéance, puis à l'échéance.
 */
class DoubleAveugleQuatreCasTest {

    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");

    private static final LocalDateTime CLOTURE = LocalDateTime.of(2026, 12, 20, 10, 0);
    private static final LocalDateTime ECHEANCE = LocalDateTime.of(2026, 12, 23, 10, 0);
    private static final LocalDateTime PREMIERE_NOTE = LocalDateTime.of(2026, 12, 21, 8, 0);
    private static final LocalDateTime SECONDE_NOTE = PREMIERE_NOTE.plusHours(1);
    private static final LocalDateTime AVANT_ECHEANCE = ECHEANCE.minusSeconds(1);

    /** Notes distinctes, pour qu'une note attribuée à la mauvaise personne se voie. */
    private static final int NOTE_DONNEE_PAR_LE_CLIENT = 1;
    private static final int NOTE_DONNEE_PAR_LE_PRESTATAIRE = 2;

    enum Cas {
        AUCUNE(false, false),
        CLIENT_SEUL(true, false),
        PRESTATAIRE_SEUL(false, true),
        LES_DEUX(true, true);

        final boolean clientNote;
        final boolean prestataireNote;

        Cas(boolean clientNote, boolean prestataireNote) {
            this.clientNote = clientNote;
            this.prestataireNote = prestataireNote;
        }
    }

    private HorlogeDeTest horloge;
    private SubmitEvaluationService soumission;
    private GetRevueDemandeService revue;
    private GetPrestataireProfileService profil;
    private ComputeTrustScoreService trustScore;

    @BeforeEach
    void setUp() {
        InMemoryUserStore users = new InMemoryUserStore();
        InMemoryDemandeStore demandes = new InMemoryDemandeStore();
        InMemoryProfileStore evaluations = new InMemoryProfileStore();
        horloge = new HorlogeDeTest(PREMIERE_NOTE);
        soumission = new SubmitEvaluationService(demandes, evaluations, evaluations, new RecordingNotificationPort(), horloge);
        revue = new GetRevueDemandeService(demandes, evaluations, horloge);
        profil = new GetPrestataireProfileService(users, evaluations, new InMemoryCertificationStore(), horloge);
        trustScore = new ComputeTrustScoreService(users, evaluations, demandes,
            new InMemoryBilanLitiges(demandes, new InMemoryLitigeStore()), horloge);

        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        demandes.existe(Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(StatutDemande.TERMINEE)
            .createdAt(CLOTURE.minusDays(2))
            .updatedAt(CLOTURE)
            .build());
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Cas.class)
    @DisplayName("avant l'échéance : rien n'est visible, sauf quand les deux ont noté")
    void avantLEcheance(Cas cas) {
        noter(cas);
        horloge.regler(AVANT_ECHEANCE);
        boolean lesDeux = cas == Cas.LES_DEUX;

        assertRecuesVisibles(PRESTATAIRE, lesDeux, NOTE_DONNEE_PAR_LE_CLIENT);
        assertRecuesVisibles(CLIENT, lesDeux, NOTE_DONNEE_PAR_LE_PRESTATAIRE);
        assertObservationsTrustScore(lesDeux ? 1 : 0);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Cas.class)
    @DisplayName("à l'échéance : chaque note soumise est révélée à l'autre partie, au profil et au Trust Score")
    void aLEcheance(Cas cas) {
        noter(cas);
        horloge.regler(ECHEANCE);

        assertRecuesVisibles(PRESTATAIRE, cas.clientNote, NOTE_DONNEE_PAR_LE_CLIENT);
        assertRecuesVisibles(CLIENT, cas.prestataireNote, NOTE_DONNEE_PAR_LE_PRESTATAIRE);
        assertObservationsTrustScore(cas.clientNote ? 1 : 0);
    }

    private void noter(Cas cas) {
        if (cas.clientNote) {
            soumission.execute(new SubmitEvaluationUseCase.Command(DEMANDE, CLIENT, NOTE_DONNEE_PAR_LE_CLIENT, "client"));
        }
        horloge.regler(SECONDE_NOTE);
        if (cas.prestataireNote) {
            soumission.execute(new SubmitEvaluationUseCase.Command(DEMANDE, PRESTATAIRE, NOTE_DONNEE_PAR_LE_PRESTATAIRE, "prestataire"));
        }
    }

    /** Ce que {@code evalue} a reçu : sur son profil public et dans la revue qu'il consulte. */
    private void assertRecuesVisibles(UUID evalue, boolean visible, int noteAttendue) {
        PrestataireProfile sonProfil = profil.execute(evalue);
        VueRevue saRevue = revue.execute(new GetRevueDemandeUseCase.Query(DEMANDE, evalue));

        if (visible) {
            assertThat(sonProfil.getEvaluations()).extracting(Evaluation::getNote).containsExactly(noteAttendue);
            assertThat(sonProfil.getNbEvaluations()).isEqualTo(1);
            assertThat(sonProfil.getNoteMoyenne()).isEqualTo(noteAttendue);
            assertThat(saRevue.noteRecue()).isNotNull();
            assertThat(saRevue.noteRecue().getNote()).isEqualTo(noteAttendue);
            assertThat(saRevue.noteRecue().getEvalueId()).isEqualTo(evalue);
        } else {
            assertThat(sonProfil.getEvaluations()).isEmpty();
            assertThat(sonProfil.getNbEvaluations()).isZero();
            assertThat(sonProfil.getNoteMoyenne()).isNull();
            assertThat(saRevue.noteRecue()).isNull();
        }
    }

    private void assertObservationsTrustScore(long attendues) {
        assertThat(trustScore.execute(PRESTATAIRE).resultatDe(MetriqueTrustScore.NOTE).observations()).isEqualTo(attendues);
    }
}
