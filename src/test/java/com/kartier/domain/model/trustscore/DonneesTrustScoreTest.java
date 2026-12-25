package com.kartier.domain.model.trustscore;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static com.kartier.domain.model.trustscore.MetriqueTrustScore.COMPLETION;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.NOTE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.VERIFICATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Les données d'un prestataire dont son Trust Score est tiré (#6), réunies en un seul endroit : la lecture unitaire
 * ({@code GET /prestataires/{id}/trust-score}) et la recherche classée (#13) en dérivent les mêmes mesures.
 */
class DonneesTrustScoreTest {

    @Test
    @DisplayName("note depuis les évaluations, complétion depuis les demandes, vérification depuis le compte ; réponse et litiges absents")
    void chaqueMesureVientDeSaSource() {
        DonneesTrustScore donnees = new DonneesTrustScore(new StatistiquesEvaluations(4, 17), new BilanDemandes(4, 1), true);

        assertThat(donnees.mesures()).containsExactlyInAnyOrderEntriesOf(Map.of(
            NOTE, new Mesure(13, 16, 4),
            COMPLETION, new Mesure(4, 5, 5),
            VERIFICATION, new Mesure(1, 1, 1)));
    }

    @Test
    @DisplayName("même calcul que par les mesures : historique de référence vérifié 85, non vérifié 63")
    void memeCalcul() {
        StatistiquesEvaluations notes = new StatistiquesEvaluations(4, 17);
        BilanDemandes bilan = new BilanDemandes(4, 1);

        TrustScore verifie = CalculTrustScore.calculer(new DonneesTrustScore(notes, bilan, true).mesures());
        TrustScore nonVerifie = CalculTrustScore.calculer(new DonneesTrustScore(notes, bilan, false).mesures());

        assertThat(verifie.score()).isEqualTo(85);
        assertThat(verifie.resultatDe(NOTE)).isEqualTo(ResultatMetrique.disponible(NOTE, new BigDecimal("81.3"), 4));
        assertThat(nonVerifie.score()).isEqualTo(63);
        assertThat(nonVerifie.resultatDe(VERIFICATION)).isEqualTo(ResultatMetrique.disponible(VERIFICATION, new BigDecimal("0.0"), 1));
    }

    @Test
    @DisplayName("sans évaluation ni demande clôturée : non calculé, même vérifié")
    void sansHistorique() {
        TrustScore score = CalculTrustScore.calculer(new DonneesTrustScore(new StatistiquesEvaluations(0, 0), new BilanDemandes(0, 0), true).mesures());

        assertThat(score.statut()).isEqualTo(StatutTrustScore.NON_CALCULE);
    }

    @Test
    @DisplayName("sources absentes : refusées")
    void sourcesObligatoires() {
        assertThatThrownBy(() -> new DonneesTrustScore(null, new BilanDemandes(0, 0), true)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DonneesTrustScore(new StatistiquesEvaluations(0, 0), null, true)).isInstanceOf(NullPointerException.class);
    }
}
