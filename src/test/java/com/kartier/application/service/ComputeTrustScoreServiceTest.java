package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandeStore;
import com.kartier.application.fake.InMemoryPositionSuiviStore;
import com.kartier.application.fake.InMemoryProfileStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.RecordingNotificationPort;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.SubmitEvaluationUseCase;
import com.kartier.application.port.in.UpdateDemandeStatutUseCase;
import com.kartier.domain.exception.PrestataireIntrouvableException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.trustscore.ResultatMetrique;
import com.kartier.domain.model.trustscore.StatutTrustScore;
import com.kartier.domain.model.trustscore.TrustScore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static com.kartier.domain.model.trustscore.MetriqueTrustScore.COMPLETION;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.LITIGES;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.NOTE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.TEMPS_REPONSE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.VERIFICATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Assemblage des sources du Trust Score (#6) : évaluations reçues, demandes clôturées et vérification
 * du compte, lues pour le seul prestataire demandé. Le score n'est pas stocké : il reflète toute nouvelle
 * évaluation révélée (#7) ou demande clôturée dès la lecture suivante.
 */
class ComputeTrustScoreServiceTest {

    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID AUTRE_PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 21, 8, 0);

    private InMemoryUserStore users;
    private InMemoryProfileStore profils;
    private InMemoryDemandeStore demandes;
    private HorlogeDeTest horloge;
    private ComputeTrustScoreService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        profils = new InMemoryProfileStore();
        demandes = new InMemoryDemandeStore();
        horloge = new HorlogeDeTest(MAINTENANT);
        service = new ComputeTrustScoreService(users, profils, demandes, horloge);
        users.existe(Utilisateurs.client(CLIENT));
    }

    @Test
    @DisplayName("note, complétion et vérification du prestataire ; réponse et litiges sans source : 85 sur 70 % de couverture")
    void assembleLesSourcesDuPrestataire() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        historiqueDeReference(PRESTATAIRE);
        historiqueContraire(AUTRE_PRESTATAIRE);

        TrustScore score = service.execute(PRESTATAIRE);

        assertThat(score.statut()).isEqualTo(StatutTrustScore.CALCULE);
        assertThat(score.score()).isEqualTo(85);
        assertThat(score.couverture()).isEqualTo(70);
        assertThat(score.metriques()).containsExactly(
            ResultatMetrique.disponible(NOTE, new BigDecimal("81.3"), 4),
            ResultatMetrique.disponible(COMPLETION, new BigDecimal("80.0"), 5),
            ResultatMetrique.indisponible(TEMPS_REPONSE),
            ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
            ResultatMetrique.indisponible(LITIGES));
    }

    @Test
    @DisplayName("la vérification vient du compte du prestataire : même historique non vérifié, 63")
    void verificationDuCompte() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().verifie(false).build());
        historiqueDeReference(PRESTATAIRE);

        TrustScore score = service.execute(PRESTATAIRE);

        assertThat(score.score()).isEqualTo(63);
        assertThat(score.resultatDe(VERIFICATION)).isEqualTo(ResultatMetrique.disponible(VERIFICATION, new BigDecimal("0.0"), 1));
    }

    @Test
    @DisplayName("prestataire sans historique, même vérifié : non calculé")
    void sansHistorique() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        historiqueContraire(AUTRE_PRESTATAIRE);

        TrustScore score = service.execute(PRESTATAIRE);

        assertThat(score.statut()).isEqualTo(StatutTrustScore.NON_CALCULE);
        assertThat(score.score()).isNull();
        assertThat(score.resultatDe(NOTE)).isEqualTo(ResultatMetrique.insuffisant(NOTE, 0));
        assertThat(score.resultatDe(COMPLETION)).isEqualTo(ResultatMetrique.insuffisant(COMPLETION, 0));
    }

    @Test
    @DisplayName("recalculé à chaque nouvelle évaluation, dès sa révélation (#7) : une note de 1 fait baisser le score à l'échéance")
    void recalculeApresNouvelleEvaluation() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        for (int i = 0; i < 3; i++) {
            evaluation(PRESTATAIRE, 5);
            demande(PRESTATAIRE, StatutDemande.TERMINEE);
        }
        UUID terminee = demande(PRESTATAIRE, StatutDemande.TERMINEE);
        assertThat(service.execute(PRESTATAIRE).score()).isEqualTo(100);

        new SubmitEvaluationService(demandes, profils, profils, new RecordingNotificationPort(), horloge)
            .execute(new SubmitEvaluationUseCase.Command(terminee, CLIENT, 1, "Travail bâclé"));

        assertThat(service.execute(PRESTATAIRE).score()).as("note cachée tant qu'elle n'est pas révélée").isEqualTo(100);

        // Clôture une heure avant MAINTENANT : échéance à MAINTENANT + 71 h, le prestataire n'ayant pas noté.
        horloge.regler(MAINTENANT.plusHours(71));
        // note : (5+5+5+1 − 4) / 16 = 12/16 ; score = 100 × (30 × 3/4 + 25 + 15) / 70 = 89,29 → 89
        TrustScore apres = service.execute(PRESTATAIRE);
        assertThat(apres.resultatDe(NOTE)).isEqualTo(ResultatMetrique.disponible(NOTE, new BigDecimal("75.0"), 4));
        assertThat(apres.score()).isEqualTo(89);
    }

    @Test
    @DisplayName("double aveugle (#7) : une note pas encore révélée n'entre pas dans le score ; révélée à l'instant même, elle y entre")
    void noteNonRevelee() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        historiqueDeReference(PRESTATAIRE);
        profils.existe(evaluation(PRESTATAIRE, 1, MAINTENANT.plusSeconds(1)));

        assertThat(service.execute(PRESTATAIRE).resultatDe(NOTE))
            .isEqualTo(ResultatMetrique.disponible(NOTE, new BigDecimal("81.3"), 4));

        profils.existe(evaluation(PRESTATAIRE, 1, MAINTENANT));

        // 5, 5, 4, 3 et 1 : (18 − 5) / 20 = 65 %
        assertThat(service.execute(PRESTATAIRE).resultatDe(NOTE))
            .isEqualTo(ResultatMetrique.disponible(NOTE, new BigDecimal("65.0"), 5));
    }

    @Test
    @DisplayName("recalculé quand une demande se termine : la complétion compte la nouvelle demande clôturée")
    void recalculeApresDemandeTerminee() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        demande(PRESTATAIRE, StatutDemande.TERMINEE);
        demande(PRESTATAIRE, StatutDemande.ANNULEE);
        UUID enCours = demande(PRESTATAIRE, StatutDemande.EN_COURS);
        assertThat(service.execute(PRESTATAIRE).statut()).isEqualTo(StatutTrustScore.NON_CALCULE);

        new UpdateDemandeStatutService(demandes, demandes, new RecordingNotificationPort(), new InMemoryPositionSuiviStore())
            .execute(new UpdateDemandeStatutUseCase.Command(enCours, PRESTATAIRE, StatutDemande.TERMINEE));

        // complétion : 2 / 3 ; score = 100 × (25 × 2/3 + 15) / 40 = 79,17 → 79
        TrustScore apres = service.execute(PRESTATAIRE);
        assertThat(apres.resultatDe(COMPLETION)).isEqualTo(ResultatMetrique.disponible(COMPLETION, new BigDecimal("66.7"), 3));
        assertThat(apres.score()).isEqualTo(79);
    }

    @Test
    @DisplayName("identifiant inconnu : prestataire introuvable")
    void inconnu() {
        assertThatThrownBy(() -> service.execute(PRESTATAIRE))
            .isInstanceOf(PrestataireIntrouvableException.class);
    }

    @ParameterizedTest(name = "compte {0} : pas de Trust Score")
    @EnumSource(value = UserRole.class, names = {"CLIENT", "ADMIN"})
    @DisplayName("un compte qui n'est pas prestataire n'a pas de Trust Score : introuvable, même avec un historique")
    void pasPrestataire(UserRole role) {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().role(role).build());
        historiqueDeReference(PRESTATAIRE);

        assertThatThrownBy(() -> service.execute(PRESTATAIRE))
            .isInstanceOf(PrestataireIntrouvableException.class);
    }

    /** Notes 5, 5, 4, 3 ; 4 terminées, 1 annulée ; les demandes en cours ou ouvertes ne comptent pas. */
    private void historiqueDeReference(UUID prestataire) {
        evaluation(prestataire, 5);
        evaluation(prestataire, 5);
        evaluation(prestataire, 4);
        evaluation(prestataire, 3);
        for (int i = 0; i < 4; i++) {
            demande(prestataire, StatutDemande.TERMINEE);
        }
        demande(prestataire, StatutDemande.ANNULEE);
        demande(prestataire, StatutDemande.EN_COURS);
        demande(prestataire, StatutDemande.EN_COURS);
        demande(prestataire, StatutDemande.OUVERTE);
    }

    /** Historique très défavorable d'un autre prestataire : il ne doit jamais se mêler au calcul. */
    private void historiqueContraire(UUID prestataire) {
        for (int i = 0; i < 6; i++) {
            evaluation(prestataire, 1);
            demande(prestataire, StatutDemande.ANNULEE);
        }
    }

    /** Évaluation révélée la veille. */
    private void evaluation(UUID evalue, int note) {
        profils.existe(evaluation(evalue, note, MAINTENANT.minusDays(1)));
    }

    private static Evaluation evaluation(UUID evalue, int note, LocalDateTime revelation) {
        return Evaluation.builder()
            .id(UUID.randomUUID())
            .demandeId(UUID.randomUUID())
            .evaluateurId(CLIENT)
            .evalueId(evalue)
            .note(note)
            .createdAt(MAINTENANT.minusDays(4))
            .revealedAt(revelation)
            .build();
    }

    private UUID demande(UUID prestataire, StatutDemande statut) {
        UUID id = UUID.randomUUID();
        demandes.existe(Demande.builder()
            .id(id)
            .clientId(CLIENT)
            .prestataireId(prestataire)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(statut)
            .createdAt(MAINTENANT.minusDays(2))
            .updatedAt(MAINTENANT.minusHours(1))
            .build());
        return id;
    }
}
