package com.kartier.domain.model.trustscore;

import com.kartier.domain.model.litige.Litige;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

import static com.kartier.domain.model.trustscore.MetriqueTrustScore.COMPLETION;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.LITIGES;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.NOTE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.VERIFICATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Les données d'un prestataire dont son Trust Score est tiré (#6, #9), réunies en un seul endroit : la lecture unitaire
 * ({@code GET /prestataires/{id}/trust-score}) et la recherche classée (#13) en dérivent les mêmes mesures, avec la même
 * limite de clôture pour les litiges.
 */
class DonneesTrustScoreTest {

    private static final BilanLitiges SANS_LITIGE_CONNU = new BilanLitiges(0, 0);

    @Test
    @DisplayName("note, complétion, vérification et litiges, chacun depuis sa source ; temps de réponse absent")
    void chaqueMesureVientDeSaSource() {
        DonneesTrustScore donnees = new DonneesTrustScore(
            new StatistiquesEvaluations(4, 17), new BilanDemandes(4, 1), true, new BilanLitiges(6, 160));

        assertThat(donnees.mesures()).containsExactlyInAnyOrderEntriesOf(Map.of(
            NOTE, new Mesure(13, 16, 4),
            COMPLETION, new Mesure(4, 5, 5),
            VERIFICATION, new Mesure(1, 1, 1),
            LITIGES, new Mesure(11, 15, 6)));
    }

    @Test
    @DisplayName("même calcul que par les mesures : historique de référence vérifié 85, non vérifié 63, sans prestation au délai écoulé")
    void memeCalcul() {
        StatistiquesEvaluations notes = new StatistiquesEvaluations(4, 17);
        BilanDemandes bilan = new BilanDemandes(4, 1);

        TrustScore verifie = CalculTrustScore.calculer(new DonneesTrustScore(notes, bilan, true, SANS_LITIGE_CONNU).mesures());
        TrustScore nonVerifie = CalculTrustScore.calculer(new DonneesTrustScore(notes, bilan, false, SANS_LITIGE_CONNU).mesures());

        assertThat(verifie.score()).isEqualTo(85);
        assertThat(verifie.resultatDe(NOTE)).isEqualTo(ResultatMetrique.disponible(NOTE, new BigDecimal("81.3"), 4));
        assertThat(verifie.resultatDe(LITIGES)).isEqualTo(ResultatMetrique.insuffisant(LITIGES, 0));
        assertThat(nonVerifie.score()).isEqualTo(63);
        assertThat(nonVerifie.resultatDe(VERIFICATION)).isEqualTo(ResultatMetrique.disponible(VERIFICATION, new BigDecimal("0.0"), 1));
    }

    @Test
    @DisplayName("litiges connus : 6 prestations, 160 centièmes perdus → 11/15 ; 100 × (30 × 13/16 + 25 × 4/5 + 15 + 15 × 11/15) / 85 = 82,8 → 83")
    void avecLitiges() {
        TrustScore score = CalculTrustScore.calculer(new DonneesTrustScore(
            new StatistiquesEvaluations(4, 17), new BilanDemandes(4, 1), true, new BilanLitiges(6, 160)).mesures());

        assertThat(score.resultatDe(LITIGES)).isEqualTo(ResultatMetrique.disponible(LITIGES, new BigDecimal("73.3"), 6));
        assertThat(score.score()).isEqualTo(83);
        assertThat(score.couverture()).isEqualTo(85);
    }

    @Test
    @DisplayName("sans évaluation, ni demande clôturée, ni prestation dont l'issue est connue : non calculé, même vérifié")
    void sansHistorique() {
        TrustScore score = CalculTrustScore.calculer(new DonneesTrustScore(
            new StatistiquesEvaluations(0, 0), new BilanDemandes(0, 0), true, SANS_LITIGE_CONNU).mesures());

        assertThat(score.statut()).isEqualTo(StatutTrustScore.NON_CALCULE);
    }

    @Test
    @DisplayName("limite de clôture des litiges : une demande terminée compte une fois son délai de signalement écoulé (7 jours)")
    void limiteDeCloture() {
        LocalDateTime maintenant = LocalDateTime.of(2026, 12, 25, 9, 0);

        assertThat(DonneesTrustScore.clotureLitigesAuPlusTard(maintenant))
            .isEqualTo(maintenant.minus(Litige.DELAI_DE_SIGNALEMENT))
            .isEqualTo(LocalDateTime.of(2026, 12, 18, 9, 0));
    }

    @Test
    @DisplayName("sources absentes : refusées")
    void sourcesObligatoires() {
        StatistiquesEvaluations notes = new StatistiquesEvaluations(0, 0);
        BilanDemandes bilan = new BilanDemandes(0, 0);
        assertThatThrownBy(() -> new DonneesTrustScore(null, bilan, true, SANS_LITIGE_CONNU)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DonneesTrustScore(notes, null, true, SANS_LITIGE_CONNU)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DonneesTrustScore(notes, bilan, true, null)).isInstanceOf(NullPointerException.class);
    }
}
