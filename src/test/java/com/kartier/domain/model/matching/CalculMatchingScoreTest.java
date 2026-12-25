package com.kartier.domain.model.matching;

import com.kartier.domain.model.trustscore.ResultatMetrique;
import com.kartier.domain.model.trustscore.StatutTrustScore;
import com.kartier.domain.model.trustscore.TrustScore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static com.kartier.domain.model.matching.MetriqueMatching.DISPONIBILITE;
import static com.kartier.domain.model.matching.MetriqueMatching.DISTANCE;
import static com.kartier.domain.model.matching.MetriqueMatching.HISTORIQUE;
import static com.kartier.domain.model.matching.MetriqueMatching.TRUST_SCORE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.COMPLETION;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.LITIGES;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.NOTE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.TEMPS_REPONSE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.VERIFICATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Score de matching (#13) : {@code 35 × distance + 25 × trust + 20 × disponibilité + 20 × historique}, en points sur
 * 100. Chaque valeur attendue est calculée à la main, en fractions exactes, puis arrondie au dixième (moitié vers le
 * haut).
 */
class CalculMatchingScoreTest {

    private static final RayonRecherche CINQ_KM = new RayonRecherche(5.0);

    @Nested
    @DisplayName("chaque combinaison de métriques")
    class Combinaisons {

        /**
         * Les 16 combinaisons de deux niveaux par métrique, calculées à la main. Distance : au rayon (0) ou au point
         * même (1). Trust : calculé 0 ou 100. Disponibilité : 1 demande en cours (1/2) ou aucune (1). Historique : aucune
         * collaboration (0) ou une (1/2).
         */
        @ParameterizedTest(name = "distance {0} km, trust {1}, {2} en cours, {3} collaboration(s) : {4}")
        @CsvSource({
            "5.0,   0, 1, 0, 10.0",
            "5.0,   0, 1, 1, 20.0",
            "5.0,   0, 0, 0, 20.0",
            "5.0,   0, 0, 1, 30.0",
            "5.0, 100, 1, 0, 35.0",
            "5.0, 100, 1, 1, 45.0",
            "5.0, 100, 0, 0, 45.0",
            "5.0, 100, 0, 1, 55.0",
            "0.0,   0, 1, 0, 45.0",
            "0.0,   0, 1, 1, 55.0",
            "0.0,   0, 0, 0, 55.0",
            "0.0,   0, 0, 1, 65.0",
            "0.0, 100, 1, 0, 70.0",
            "0.0, 100, 1, 1, 80.0",
            "0.0, 100, 0, 0, 80.0",
            "0.0, 100, 0, 1, 90.0",
        })
        @DisplayName("deux niveaux par métrique, 16 combinaisons : score et détail de chaque métrique")
        void seizeCombinaisons(double distanceKm, int trust, long enCours, long collaborations, String attendu) {
            ScoreMatching score = CalculMatchingScore.calculer(
                new CriteresMatching(distanceKm, CINQ_KM, calcule(trust), enCours, collaborations));

            assertThat(score.score()).isEqualTo(new BigDecimal(attendu));
            assertThat(score.metriques()).containsExactly(
                ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal(distanceKm == 0.0 ? "100.0" : "0.0")),
                ResultatMetriqueMatching.mesuree(TRUST_SCORE, new BigDecimal(trust == 0 ? "0.0" : "100.0")),
                ResultatMetriqueMatching.mesuree(DISPONIBILITE, new BigDecimal(enCours == 0 ? "100.0" : "50.0")),
                ResultatMetriqueMatching.mesuree(HISTORIQUE, new BigDecimal(collaborations == 0 ? "0.0" : "50.0")));
        }

        @Test
        @DisplayName("toutes les métriques au plus bas atteignable : 35×0 + 25×0 + 20×(1/4) + 20×0 = 5,0")
        void plancher() {
            ScoreMatching score = CalculMatchingScore.calculer(new CriteresMatching(5.0, CINQ_KM, calcule(0), 3, 0));

            assertThat(score.score()).isEqualTo(new BigDecimal("5.0"));
        }

        @Test
        @DisplayName("historique et disponibilité ne saturent jamais : 99 collaborations, aucune charge, au point même, trust 100 → 99,8")
        void plafond() {
            // 35 + 25 + 20 + 20 × 99/100 = 99,8
            ScoreMatching score = CalculMatchingScore.calculer(new CriteresMatching(0.0, CINQ_KM, calcule(100), 0, 99));

            assertThat(score.score()).isEqualTo(new BigDecimal("99.8"));
        }
    }

    @Nested
    @DisplayName("distance : 1 − d / rayon")
    class Distance {

        @ParameterizedTest(name = "{0} km dans un rayon de {1} km : {2} %")
        @CsvSource({
            "0.0,   5.0, 100.0",
            "5.0,   5.0, 0.0",
            "2.5,   5.0, 50.0",
            "1.25,  5.0, 75.0",
            "4.0,  10.0, 60.0",
            "4.0,  20.0, 80.0",
            "0.1,   0.3, 66.7",
        })
        @DisplayName("décroît linéairement de 1 (au point de recherche) à 0 (au bord du rayon)")
        void lineaire(double distanceKm, double rayonKm, String attendu) {
            assertThat(CalculMatchingScore.distance(distanceKm, new RayonRecherche(rayonKm)).enPourcentageAuDixieme())
                .isEqualTo(new BigDecimal(attendu));
        }

        @Test
        @DisplayName("calcul exact sur les décimaux affichés : 0,1 km dans 0,3 km vaut exactement 2/3 (0,3 − 0,1 ≠ 0,2 en double)")
        void exacte() {
            assertThat(CalculMatchingScore.distance(0.1, new RayonRecherche(0.3))).isEqualTo(Proportion.de(2, 3));
        }

        @Test
        @DisplayName("plus le rayon est grand, moins chaque kilomètre pèse : 4 km valent 20 % dans 5 km, 80 % dans 20 km")
        void relativeAuRayon() {
            assertThat(CalculMatchingScore.distance(4.0, CINQ_KM)).isEqualTo(Proportion.de(1, 5));
            assertThat(CalculMatchingScore.distance(4.0, new RayonRecherche(20.0))).isEqualTo(Proportion.de(4, 5));
        }

        @Test
        @DisplayName("au-delà du rayon (arrondi de la base) : 0, jamais négatif")
        void auDelaDuRayon() {
            assertThat(CalculMatchingScore.distance(5.000000000000001, CINQ_KM)).isEqualTo(Proportion.ZERO);
            assertThat(CalculMatchingScore.distance(9.0, CINQ_KM)).isEqualTo(Proportion.ZERO);
        }

        @ParameterizedTest(name = "distance {0} : refusée")
        @ValueSource(doubles = {-0.5, Double.NaN, Double.POSITIVE_INFINITY})
        @DisplayName("distance négative ou non finie : refusée, jamais normalisée en silence")
        void invalide(double distanceKm) {
            assertThatThrownBy(() -> new CriteresMatching(distanceKm, CINQ_KM, calcule(50), 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("1,25 km dans 5 km, trust 0, libre, sans historique : 35 × 3/4 + 20 = 46,25 → 46,3 (moitié vers le haut)")
        void arrondi() {
            ScoreMatching score = CalculMatchingScore.calculer(new CriteresMatching(1.0, new RayonRecherche(4.0), calcule(0), 0, 0));

            assertThat(score.resultatDe(DISTANCE).valeur()).isEqualTo(new BigDecimal("75.0"));
            assertThat(score.score()).isEqualTo(new BigDecimal("46.3"));
        }
    }

    @Nested
    @DisplayName("trust : score / 100, ou valeur neutre 1/2 s'il n'est pas calculé")
    class Trust {

        @ParameterizedTest(name = "trust {0} : {0} %")
        @ValueSource(ints = {0, 1, 50, 85, 100})
        @DisplayName("Trust Score calculé : sa valeur sur 100, mesurée (0 compris : c'est une mesure, pas une absence)")
        void trustCalcule(int trust) {
            ResultatMetriqueMatching resultat = CalculMatchingScore
                .calculer(new CriteresMatching(0.0, CINQ_KM, calcule(trust), 0, 0))
                .resultatDe(TRUST_SCORE);

            assertThat(resultat).isEqualTo(ResultatMetriqueMatching.mesuree(TRUST_SCORE, BigDecimal.valueOf(trust).setScale(1)));
        }

        @Test
        @DisplayName("prestataire sans historique (NON_CALCULE) : valeur neutre 50 %, signalée NEUTRE ; 35 + 12,5 + 20 = 67,5")
        void trustNonCalcule() {
            ScoreMatching score = CalculMatchingScore.calculer(new CriteresMatching(0.0, CINQ_KM, nonCalcule(), 0, 0));

            assertThat(score.resultatDe(TRUST_SCORE)).isEqualTo(ResultatMetriqueMatching.neutre(TRUST_SCORE, new BigDecimal("50.0")));
            assertThat(score.score()).isEqualTo(new BigDecimal("67.5"));
            assertThat(CalculMatchingScore.TRUST_SCORE_NEUTRE).isEqualTo(Proportion.de(1, 2));
        }

        @Test
        @DisplayName("ni puni ni favorisé : un nouveau venu passe derrière un trust de 51 et devant un trust de 49, à critères égaux")
        void neutreEntreLesMesures() {
            BigDecimal nouveau = scorePourTrust(nonCalcule());

            assertThat(nouveau).isGreaterThan(scorePourTrust(calcule(49)));
            assertThat(nouveau).isLessThan(scorePourTrust(calcule(51)));
            assertThat(nouveau).isEqualTo(scorePourTrust(calcule(50)));
        }

        private BigDecimal scorePourTrust(TrustScore trust) {
            return CalculMatchingScore.calculer(new CriteresMatching(2.0, CINQ_KM, trust, 1, 0)).score();
        }
    }

    @Nested
    @DisplayName("disponibilité : 1 / (1 + demandes en cours)")
    class Disponibilite {

        @ParameterizedTest(name = "{0} demande(s) en cours : {1} %")
        @CsvSource({
            "0, 100.0",
            "1, 50.0",
            "2, 33.3",
            "3, 25.0",
            "9, 10.0",
        })
        @DisplayName("libre : 1 ; chaque demande en cours de plus réduit la disponibilité, sans jamais l'annuler")
        void charge(long enCours, String attendu) {
            assertThat(CalculMatchingScore.disponibilite(enCours).enPourcentageAuDixieme()).isEqualTo(new BigDecimal(attendu));
        }

        @Test
        @DisplayName("nombre négatif : refusé")
        void negatif() {
            assertThatThrownBy(() -> new CriteresMatching(0.0, CINQ_KM, calcule(50), -1, 0)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("historique : n / (n + 1) collaborations réussies avec ce client")
    class Historique {

        @ParameterizedTest(name = "{0} collaboration(s) : {1} %")
        @CsvSource({
            "0, 0.0",
            "1, 50.0",
            "2, 66.7",
            "3, 75.0",
            "9, 90.0",
        })
        @DisplayName("aucune : 0 ; la première vaut la moitié, les suivantes de moins en moins")
        void collaborations(long collaborations, String attendu) {
            assertThat(CalculMatchingScore.historique(collaborations).enPourcentageAuDixieme()).isEqualTo(new BigDecimal(attendu));
        }

        @Test
        @DisplayName("nombre négatif : refusé")
        void negatif() {
            assertThatThrownBy(() -> new CriteresMatching(0.0, CINQ_KM, calcule(50), 0, -1)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("score exact, puis arrondi")
    class Exactitude {

        @Test
        @DisplayName("35×2/3 + 25×0,85 + 20×1/2 + 20×2/3 = 67,917 → 67,9 ; détails au dixième, score sur les valeurs exactes")
        void melange() {
            // distance 2/3 (1 km dans 3 km), trust 85, 1 en cours, 2 collaborations :
            // 70/3 + 21,25 + 10 + 40/3 = 36,6667 + 31,25 = 67,9167 → 67,9
            ScoreMatching score = CalculMatchingScore.calculer(new CriteresMatching(1.0, new RayonRecherche(3.0), calcule(85), 1, 2));

            assertThat(score.metriques()).containsExactly(
                ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal("66.7")),
                ResultatMetriqueMatching.mesuree(TRUST_SCORE, new BigDecimal("85.0")),
                ResultatMetriqueMatching.mesuree(DISPONIBILITE, new BigDecimal("50.0")),
                ResultatMetriqueMatching.mesuree(HISTORIQUE, new BigDecimal("66.7")));
            assertThat(score.score()).isEqualTo(new BigDecimal("67.9"));
        }

        @Test
        @DisplayName("déterministe : les mêmes critères donnent toujours le même score")
        void deterministe() {
            CriteresMatching criteres = new CriteresMatching(1.7, CINQ_KM, calcule(73), 2, 1);

            assertThat(CalculMatchingScore.calculer(criteres)).isEqualTo(CalculMatchingScore.calculer(criteres));
        }
    }

    /** Trust Score calculé de valeur {@code score} (le détail des métriques n'intervient pas dans le matching). */
    static TrustScore calcule(int score) {
        return new TrustScore(StatutTrustScore.CALCULE, score, List.of(
            ResultatMetrique.disponible(NOTE, BigDecimal.valueOf(score), 3),
            ResultatMetrique.insuffisant(COMPLETION, 0),
            ResultatMetrique.indisponible(TEMPS_REPONSE),
            ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
            ResultatMetrique.indisponible(LITIGES)));
    }

    /** Trust Score d'un prestataire sans historique suffisant. */
    static TrustScore nonCalcule() {
        return new TrustScore(StatutTrustScore.NON_CALCULE, null, List.of(
            ResultatMetrique.insuffisant(NOTE, 1),
            ResultatMetrique.insuffisant(COMPLETION, 2),
            ResultatMetrique.indisponible(TEMPS_REPONSE),
            ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
            ResultatMetrique.indisponible(LITIGES)));
    }
}
