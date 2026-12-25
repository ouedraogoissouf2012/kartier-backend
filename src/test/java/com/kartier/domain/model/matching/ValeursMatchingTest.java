package com.kartier.domain.model.matching;

import com.kartier.domain.model.trustscore.BilanDemandes;
import com.kartier.domain.model.trustscore.TrustScore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static com.kartier.domain.model.matching.CalculMatchingScoreTest.calcule;
import static com.kartier.domain.model.matching.MetriqueMatching.DISPONIBILITE;
import static com.kartier.domain.model.matching.MetriqueMatching.DISTANCE;
import static com.kartier.domain.model.matching.MetriqueMatching.HISTORIQUE;
import static com.kartier.domain.model.matching.MetriqueMatching.TRUST_SCORE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Invariants des valeurs du matching (#13) : une donnée incohérente est refusée, jamais corrigée en silence. */
class ValeursMatchingTest {

    @Nested
    @DisplayName("ResultatMetriqueMatching")
    class Resultat {

        @Test
        @DisplayName("valeur en pourcentage de [0, 100], au dixième")
        void bornes() {
            assertThatCode(() -> ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal("0.0"))).doesNotThrowAnyException();
            assertThatCode(() -> ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal("100.0"))).doesNotThrowAnyException();
            assertThat(ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal("50")).valeur()).isEqualTo(new BigDecimal("50.0"));
            assertThatThrownBy(() -> ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal("100.1"))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal("-0.1"))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal("12.34"))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ResultatMetriqueMatching.mesuree(null, BigDecimal.ONE)).isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("ScoreMatching")
    class Score {

        private final List<ResultatMetriqueMatching> quatre = List.of(
            ResultatMetriqueMatching.mesuree(DISTANCE, new BigDecimal("100.0")),
            ResultatMetriqueMatching.mesuree(TRUST_SCORE, new BigDecimal("100.0")),
            ResultatMetriqueMatching.mesuree(DISPONIBILITE, new BigDecimal("100.0")),
            ResultatMetriqueMatching.mesuree(HISTORIQUE, new BigDecimal("0.0")));

        @Test
        @DisplayName("un score de [0, 100] au dixième, et le détail des quatre métriques dans l'ordre de la formule")
        void valide() {
            ScoreMatching score = new ScoreMatching(new BigDecimal("80.0"), quatre);

            assertThat(score.resultatDe(TRUST_SCORE)).isEqualTo(quatre.get(1));
            assertThat(score.resultatDe(HISTORIQUE)).isEqualTo(quatre.get(3));
        }

        @Test
        @DisplayName("score hors bornes, pas au dixième, ou détail incomplet ou désordonné : refusé")
        void invalide() {
            assertThatThrownBy(() -> new ScoreMatching(new BigDecimal("100.1"), quatre)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ScoreMatching(new BigDecimal("-1.0"), quatre)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ScoreMatching(new BigDecimal("80.05"), quatre)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ScoreMatching(new BigDecimal("80.0"), quatre.subList(0, 3))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ScoreMatching(new BigDecimal("80.0"),
                List.of(quatre.get(1), quatre.get(0), quatre.get(2), quatre.get(3)))).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("ActiviteDemandes")
    class Activite {

        @Test
        @DisplayName("bilan des demandes clôturées et demandes en cours, positifs ou nuls")
        void valide() {
            ActiviteDemandes activite = new ActiviteDemandes(new BilanDemandes(4, 1), 2);

            assertThat(activite.bilan()).isEqualTo(new BilanDemandes(4, 1));
            assertThat(activite.enCours()).isEqualTo(2);
            assertThat(ActiviteDemandes.AUCUNE).isEqualTo(new ActiviteDemandes(new BilanDemandes(0, 0), 0));
        }

        @Test
        @DisplayName("bilan absent ou demandes en cours négatives : refusés")
        void invalide() {
            assertThatThrownBy(() -> new ActiviteDemandes(null, 0)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new ActiviteDemandes(new BilanDemandes(0, 0), -1)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("CriteresMatching")
    class Criteres {

        @ParameterizedTest(name = "rayon ou trust absent")
        @ValueSource(booleans = {true, false})
        @DisplayName("rayon et Trust Score obligatoires")
        void obligatoires(boolean sansRayon) {
            RayonRecherche rayon = sansRayon ? null : new RayonRecherche(5.0);
            TrustScore trust = sansRayon ? calcule(50) : null;

            assertThatThrownBy(() -> new CriteresMatching(1.0, rayon, trust, 0, 0)).isInstanceOf(NullPointerException.class);
        }
    }
}
