package com.kartier.domain.model.trustscore;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static com.kartier.domain.model.trustscore.MetriqueTrustScore.COMPLETION;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.LITIGES;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.NOTE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.TEMPS_REPONSE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.VERIFICATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Invariants des résultats : un Trust Score incohérent ne peut pas être construit, même hors de {@link CalculTrustScore}. */
class ResultatsTrustScoreTest {

    @Nested
    @DisplayName("ResultatMetrique")
    class Resultat {

        @Test
        @DisplayName("disponible : valeur entre 0 et 100, au dixième, et nombre d'observations")
        void disponible() {
            ResultatMetrique resultat = ResultatMetrique.disponible(NOTE, new BigDecimal("81.3"), 4);

            assertThat(resultat.statut()).isEqualTo(StatutMetrique.DISPONIBLE);
            assertThat(resultat.valeur()).isEqualTo(new BigDecimal("81.3"));
            assertThat(resultat.observations()).isEqualTo(4L);
        }

        @Test
        @DisplayName("la valeur est toujours au dixième : 80 et 80.0 sont la même valeur")
        void echelleNormalisee() {
            assertThat(ResultatMetrique.disponible(COMPLETION, new BigDecimal("80"), 5))
                .isEqualTo(ResultatMetrique.disponible(COMPLETION, new BigDecimal("80.0"), 5));
        }

        @Test
        @DisplayName("disponible hors de [0, 100], plus précis que le dixième, sans valeur ou sans observations : refusé")
        void disponibleIncoherent() {
            assertThatThrownBy(() -> ResultatMetrique.disponible(NOTE, new BigDecimal("100.1"), 4))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ResultatMetrique.disponible(NOTE, new BigDecimal("-0.1"), 4))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ResultatMetrique.disponible(NOTE, new BigDecimal("81.25"), 4))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ResultatMetrique(NOTE, StatutMetrique.DISPONIBLE, null, 4L))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ResultatMetrique(NOTE, StatutMetrique.DISPONIBLE, new BigDecimal("50.0"), null))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("insuffisant : des observations mais pas de valeur")
        void insuffisant() {
            ResultatMetrique resultat = ResultatMetrique.insuffisant(NOTE, 2);

            assertThat(resultat.statut()).isEqualTo(StatutMetrique.INSUFFISANT);
            assertThat(resultat.valeur()).isNull();
            assertThat(resultat.observations()).isEqualTo(2L);
            assertThatThrownBy(() -> new ResultatMetrique(NOTE, StatutMetrique.INSUFFISANT, new BigDecimal("50.0"), 2L))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ResultatMetrique.insuffisant(NOTE, -1))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("indisponible : ni valeur, ni observations")
        void indisponible() {
            ResultatMetrique resultat = ResultatMetrique.indisponible(LITIGES);

            assertThat(resultat.statut()).isEqualTo(StatutMetrique.INDISPONIBLE);
            assertThat(resultat.valeur()).isNull();
            assertThat(resultat.observations()).isNull();
            assertThatThrownBy(() -> new ResultatMetrique(LITIGES, StatutMetrique.INDISPONIBLE, null, 0L))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("métrique ou statut absent : refusé")
        void champsObligatoires() {
            assertThatThrownBy(() -> new ResultatMetrique(null, StatutMetrique.INDISPONIBLE, null, null))
                .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new ResultatMetrique(NOTE, null, null, null))
                .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("TrustScore")
    class Score {

        @Test
        @DisplayName("la couverture est la somme des poids des métriques disponibles d'un score calculé")
        void couverture() {
            TrustScore score = new TrustScore(StatutTrustScore.CALCULE, 85, situationActuelle());

            assertThat(score.couverture()).isEqualTo(70);
            assertThat(score.resultatDe(COMPLETION).valeur()).isEqualTo(new BigDecimal("80.0"));
        }

        @Test
        @DisplayName("non calculé : pas de score, couverture nulle même si la vérification est connue")
        void nonCalcule() {
            List<ResultatMetrique> metriques = List.of(
                ResultatMetrique.insuffisant(NOTE, 1),
                ResultatMetrique.insuffisant(COMPLETION, 0),
                ResultatMetrique.indisponible(TEMPS_REPONSE),
                ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
                ResultatMetrique.indisponible(LITIGES));

            TrustScore score = new TrustScore(StatutTrustScore.NON_CALCULE, null, metriques);

            assertThat(score.couverture()).isZero();
        }

        @Test
        @DisplayName("statut et score incohérents, ou score hors de [0, 100] : refusés")
        void scoreIncoherent() {
            assertThatThrownBy(() -> new TrustScore(StatutTrustScore.CALCULE, null, situationActuelle()))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TrustScore(StatutTrustScore.NON_CALCULE, 50, situationActuelle()))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TrustScore(StatutTrustScore.CALCULE, 101, situationActuelle()))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TrustScore(StatutTrustScore.CALCULE, -1, situationActuelle()))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("score calculé sans aucune métrique disponible : refusé")
        void calculeSansMetriqueDisponible() {
            List<ResultatMetrique> aucune = List.of(
                ResultatMetrique.indisponible(NOTE),
                ResultatMetrique.indisponible(COMPLETION),
                ResultatMetrique.indisponible(TEMPS_REPONSE),
                ResultatMetrique.indisponible(VERIFICATION),
                ResultatMetrique.indisponible(LITIGES));

            assertThatThrownBy(() -> new TrustScore(StatutTrustScore.CALCULE, 50, aucune))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("une métrique par entrée de la formule, dans son ordre : sinon refusé")
        void unResultatParMetriqueDansLOrdre() {
            List<ResultatMetrique> incomplete = situationActuelle().subList(0, 4);
            List<ResultatMetrique> desordre = new ArrayList<>(situationActuelle());
            desordre.set(0, situationActuelle().get(1));
            desordre.set(1, situationActuelle().get(0));

            assertThatThrownBy(() -> new TrustScore(StatutTrustScore.CALCULE, 85, incomplete))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TrustScore(StatutTrustScore.CALCULE, 85, desordre))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("la liste des métriques est copiée : modifier la source ne change pas le score")
        void copieDefensive() {
            List<ResultatMetrique> source = new ArrayList<>(situationActuelle());
            TrustScore score = new TrustScore(StatutTrustScore.CALCULE, 85, source);

            source.set(3, ResultatMetrique.disponible(VERIFICATION, new BigDecimal("0.0"), 1));

            assertThat(score.resultatDe(VERIFICATION).valeur()).isEqualTo(new BigDecimal("100.0"));
            assertThatThrownBy(() -> score.metriques().clear()).isInstanceOf(UnsupportedOperationException.class);
        }
    }

    private static List<ResultatMetrique> situationActuelle() {
        return List.of(
            ResultatMetrique.disponible(NOTE, new BigDecimal("81.3"), 4),
            ResultatMetrique.disponible(COMPLETION, new BigDecimal("80.0"), 5),
            ResultatMetrique.indisponible(TEMPS_REPONSE),
            ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
            ResultatMetrique.indisponible(LITIGES));
    }
}
