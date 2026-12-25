package com.kartier.domain.model.trustscore;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Agrégats lus en base pour le Trust Score : une donnée incohérente est refusée, jamais normalisée en silence. */
class SourcesTrustScoreTest {

    @Nested
    @DisplayName("StatistiquesEvaluations")
    class Evaluations {

        @ParameterizedTest(name = "{0} évaluation(s), somme {1} : acceptée")
        @CsvSource({
            "0, 0",
            "1, 1",
            "1, 5",
            "4, 17",
            "3, 15",
        })
        @DisplayName("la somme des notes est comprise entre 1 × nombre et 5 × nombre")
        void coherentes(long nombre, long somme) {
            assertThatCode(() -> new StatistiquesEvaluations(nombre, somme)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0} évaluation(s), somme {1} : refusée")
        @CsvSource({
            "-1, 0",
            "0,  1",
            "2,  1",
            "2,  11",
            "1,  0",
            "1,  -1",
        })
        @DisplayName("nombre négatif, ou somme impossible avec des notes de 1 à 5 : refusées")
        void incoherentes(long nombre, long somme) {
            assertThatThrownBy(() -> new StatistiquesEvaluations(nombre, somme))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("BilanDemandes")
    class Demandes {

        @Test
        @DisplayName("des compteurs nuls ou positifs sont acceptés")
        void positifs() {
            assertThatCode(() -> new BilanDemandes(0, 0)).doesNotThrowAnyException();
            assertThatCode(() -> new BilanDemandes(4, 1)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "terminées {0}, annulées {1} : refusé")
        @CsvSource({
            "-1, 0",
            "0, -1",
        })
        @DisplayName("un compteur négatif est refusé")
        void negatifs(long terminees, long annulees) {
            assertThatThrownBy(() -> new BilanDemandes(terminees, annulees))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("BilanLitiges")
    class Litiges {

        @ParameterizedTest(name = "{0} prestation(s), pertes {1} : accepté")
        @CsvSource({
            "0, 0",
            "1, 0",
            "1, 100",
            "3, 150",
        })
        @DisplayName("les pertes, en centièmes de litige, vont de 0 à 100 × prestations")
        void coherents(long prestations, long pertes) {
            assertThatCode(() -> new BilanLitiges(prestations, pertes)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0} prestation(s), pertes {1} : refusé")
        @CsvSource({
            "-1, 0",
            "1,  -1",
            "0,  1",
            "1,  101",
            "2,  201",
        })
        @DisplayName("compteur négatif, ou plus d'un litige perdu par prestation : refusés")
        void incoherents(long prestations, long pertes) {
            assertThatThrownBy(() -> new BilanLitiges(prestations, pertes))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
