package com.kartier.domain.model.heatmap;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Taux de satisfaction d'un quartier (#15) : part des notes de 4 ou 5 parmi les notes révélées des clients, calculée à
 * partir de 5 notes ; en dessous, « non calculé » avec le seul nombre de notes.
 */
class TauxSatisfactionTest {

    @Test
    @DisplayName("règles publiées : satisfait à partir de 4 étoiles, calculé à partir de 5 notes")
    void regles() {
        assertThat(TauxSatisfaction.NOTE_SATISFAISANTE).isEqualTo(4);
        assertThat(TauxSatisfaction.NOTES_MINIMALES).isEqualTo(5);
    }

    @Test
    @DisplayName("aucune note : non calculé, 0 note, ni taux ni nombre de notes satisfaisantes")
    void aucuneNote() {
        assertThat(TauxSatisfaction.mesurer(RepartitionNotes.AUCUNE))
            .isEqualTo(new TauxSatisfaction(StatutSatisfaction.NON_CALCULE, 0, null, null));
    }

    @Test
    @DisplayName("4 notes, toutes à 5 : non calculé (seuil de 5 notes), le nombre de satisfaites n'est pas exposé")
    void sousLeSeuil() {
        assertThat(TauxSatisfaction.mesurer(new RepartitionNotes(0, 0, 0, 0, 4)))
            .isEqualTo(new TauxSatisfaction(StatutSatisfaction.NON_CALCULE, 4, null, null));
    }

    @Test
    @DisplayName("5 notes : calculé ; 5 notes à 5 → 100,0 %")
    void auSeuil() {
        assertThat(TauxSatisfaction.mesurer(new RepartitionNotes(0, 0, 0, 0, 5)))
            .isEqualTo(new TauxSatisfaction(StatutSatisfaction.CALCULE, 5, 5L, new BigDecimal("100.0")));
    }

    @ParameterizedTest(name = "notes 1★ à 5★ = {0} {1} {2} {3} {4} → {5}/{6} = {7} %")
    @CsvSource({
        // Seuil de satisfaction : 3 ne satisfait pas, 4 et 5 satisfont.
        "0, 0, 5, 0, 0, 0, 5, 0.0",
        "0, 0, 0, 5, 0, 5, 5, 100.0",
        "1, 1, 1, 1, 1, 2, 5, 40.0",
        "2, 0, 1, 1, 1, 2, 5, 40.0",
        "0, 0, 3, 2, 0, 2, 5, 40.0",
        // Arrondi au dixième, la moitié vers le haut : 6/9 = 66,66… → 66,7 ; 1/16 = 6,25 → 6,3 ; 3/16 = 18,75 → 18,8.
        "1, 0, 2, 3, 3, 6, 9, 66.7",
        "15, 0, 0, 1, 0, 1, 16, 6.3",
        "0, 13, 0, 0, 3, 3, 16, 18.8",
        "5, 0, 0, 0, 1, 1, 6, 16.7",
        "0, 0, 0, 0, 1000003, 1000003, 1000003, 100.0"
    })
    @DisplayName("taux = notes de 4 ou 5 / notes révélées, en pourcentage au dixième, la moitié vers le haut")
    void taux(long n1, long n2, long n3, long n4, long n5, long satisfaites, long notes, String pourcentage) {
        assertThat(TauxSatisfaction.mesurer(new RepartitionNotes(n1, n2, n3, n4, n5))).isEqualTo(
            new TauxSatisfaction(StatutSatisfaction.CALCULE, notes, satisfaites, new BigDecimal(pourcentage)));
    }

    @Nested
    @DisplayName("invariants : aucun taux incohérent ne se construit")
    class Invariants {

        @Test
        @DisplayName("calculé : un taux et un nombre de notes satisfaisantes, au moins 5 notes, taux exact au dixième")
        void calcule() {
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.CALCULE, 4, 4L, new BigDecimal("100.0")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.CALCULE, 5, null, new BigDecimal("100.0")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.CALCULE, 5, 5L, null))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.CALCULE, 5, 6L, new BigDecimal("120.0")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.CALCULE, 5, -1L, new BigDecimal("-20.0")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.CALCULE, 5, 4L, new BigDecimal("79.9")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.CALCULE, 5, 4L, new BigDecimal("80")))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("non calculé : ni taux ni notes satisfaisantes, et moins de 5 notes")
        void nonCalcule() {
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.NON_CALCULE, 2, 1L, null))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.NON_CALCULE, 2, null, new BigDecimal("50.0")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.NON_CALCULE, 5, null, null))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(StatutSatisfaction.NON_CALCULE, -1, null, null))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new TauxSatisfaction(null, 0, null, null)).isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("répartition des notes révélées")
    class Repartition {

        @Test
        @DisplayName("total et notes d'au moins n étoiles")
        void totalEtAuMoins() {
            RepartitionNotes repartition = new RepartitionNotes(1, 2, 3, 4, 5);

            assertThat(repartition.total()).isEqualTo(15);
            assertThat(repartition.auMoins(1)).isEqualTo(15);
            assertThat(repartition.auMoins(3)).isEqualTo(12);
            assertThat(repartition.auMoins(4)).isEqualTo(9);
            assertThat(repartition.auMoins(5)).isEqualTo(5);
            assertThat(RepartitionNotes.AUCUNE.total()).isZero();
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 6, -1})
        @DisplayName("une note hors de 1 à 5 n'existe pas")
        void noteHorsEchelle(int note) {
            assertThatThrownBy(() -> RepartitionNotes.AUCUNE.auMoins(note)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("un compte négatif est refusé")
        void negatif() {
            assertThatThrownBy(() -> new RepartitionNotes(-1, 0, 0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new RepartitionNotes(0, 0, 0, 0, -1)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("débordement : refusé plutôt que faux")
        void debordement() {
            RepartitionNotes enorme = new RepartitionNotes(Long.MAX_VALUE, 1, 0, 0, 0);

            assertThatThrownBy(enorme::total).isInstanceOf(ArithmeticException.class);
        }
    }
}
