package com.kartier.domain.model.trustscore;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Normalisation de chaque source en une fraction exacte de [0, 1] (1 = le plus favorable). Les fractions
 * sont réduites : deux mesures de même valeur et de même nombre d'observations sont égales.
 */
class MesureTest {

    @Nested
    @DisplayName("note : (moyenne − 1) / 4")
    class Note {

        @ParameterizedTest(name = "{0} évaluation(s), somme {1} → {2}/{3}")
        @CsvSource({
            "1, 5,  1,  1",   // une note de 5 : le maximum
            "1, 1,  0,  1",   // une note de 1 : le minimum, pas 1/5
            "2, 6,  1,  2",   // 3 et 3 : le milieu de l'échelle
            "4, 17, 13, 16",  // 5, 5, 4, 3 : moyenne 4,25
            "3, 15, 1,  1",
            "9, 11, 1,  18",  // sept 1 et deux 2
        })
        @DisplayName("la moyenne est ramenée linéairement de [1, 5] à [0, 1]")
        void normalisee(long nombre, long somme, long numerateur, long denominateur) {
            Mesure mesure = Mesure.note(new StatistiquesEvaluations(nombre, somme));

            assertThat(mesure).isEqualTo(new Mesure(numerateur, denominateur, nombre));
        }

        @Test
        @DisplayName("aucune évaluation : aucune observation, pas une note de 0")
        void sansEvaluation() {
            assertThat(Mesure.note(new StatistiquesEvaluations(0, 0))).isEqualTo(Mesure.sansObservation());
        }
    }

    @Nested
    @DisplayName("complétion : terminées / (terminées + annulées)")
    class Completion {

        @ParameterizedTest(name = "{0} terminée(s), {1} annulée(s) → {2}/{3} sur {4}")
        @CsvSource({
            "4, 1, 4, 5, 5",
            "3, 1, 3, 4, 4",
            "5, 0, 1, 1, 5",
            "0, 3, 0, 1, 3",
            "2, 2, 1, 2, 4",
        })
        @DisplayName("part des demandes clôturées qui ont abouti")
        void taux(long terminees, long annulees, long numerateur, long denominateur, long observations) {
            Mesure mesure = Mesure.completion(new BilanDemandes(terminees, annulees));

            assertThat(mesure).isEqualTo(new Mesure(numerateur, denominateur, observations));
        }

        @Test
        @DisplayName("aucune demande clôturée : aucune observation, pas un taux de 0")
        void sansDemandeCloturee() {
            assertThat(Mesure.completion(new BilanDemandes(0, 0))).isEqualTo(Mesure.sansObservation());
        }
    }

    @Nested
    @DisplayName("litiges (#9) : 1 − pertes / prestations")
    class Litiges {

        @ParameterizedTest(name = "{0} prestation(s), pertes {1} centièmes → {2}/{3} sur {0}")
        @CsvSource({
            "5, 0,   1,  1",   // aucun litige perdu : le maximum
            "4, 100, 3,  4",   // un litige perdu en entier sur 4 prestations
            "4, 60,  17, 20",  // un partage laissant 40 % au prestataire : 0,6 litige perdu
            "3, 300, 0,  1",   // trois litiges perdus sur trois : le minimum
            "2, 150, 1,  4",
        })
        @DisplayName("chaque litige tranché compte pour la part que le prestataire a perdue")
        void taux(long prestations, long pertes, long numerateur, long denominateur) {
            Mesure mesure = Mesure.litiges(new BilanLitiges(prestations, pertes));

            assertThat(mesure).isEqualTo(new Mesure(numerateur, denominateur, prestations));
        }

        @Test
        @DisplayName("aucune prestation dont l'issue est connue : aucune observation, pas un taux de 100 %")
        void sansPrestation() {
            assertThat(Mesure.litiges(new BilanLitiges(0, 0))).isEqualTo(Mesure.sansObservation());
        }
    }

    @Nested
    @DisplayName("vérification : 1 ou 0")
    class Verification {

        @Test
        @DisplayName("compte vérifié : 1, sur une observation")
        void verifie() {
            assertThat(Mesure.verification(true)).isEqualTo(new Mesure(1, 1, 1));
        }

        @Test
        @DisplayName("compte non vérifié : 0, sur une observation")
        void nonVerifie() {
            assertThat(Mesure.verification(false)).isEqualTo(new Mesure(0, 1, 1));
        }
    }

    @Nested
    @DisplayName("invariants")
    class Invariants {

        @Test
        @DisplayName("la fraction est réduite : 13/16 et 26/32 sont la même mesure, 0/7 vaut 0/1")
        void reduite() {
            assertThat(new Mesure(26, 32, 4)).isEqualTo(new Mesure(13, 16, 4));
            assertThat(new Mesure(0, 7, 3)).isEqualTo(new Mesure(0, 1, 3));
        }

        @Test
        @DisplayName("sans observation, la mesure n'a pas de valeur")
        void sansObservation() {
            assertThat(Mesure.sansObservation()).isEqualTo(new Mesure(0, 0, 0));
            assertThat(Mesure.sansObservation().aDesObservations()).isFalse();
            assertThat(new Mesure(1, 2, 1).aDesObservations()).isTrue();
        }

        @ParameterizedTest(name = "{0}/{1} sur {2} observation(s) : refusée")
        @CsvSource({
            "1,  2, -1",   // observations négatives
            "3,  2,  1",   // au-dessus de 1
            "-1, 2,  1",   // en dessous de 0
            "0,  0,  1",   // dénominateur nul avec des observations
            "1, -2,  1",   // dénominateur négatif
            "1,  2,  0",   // une valeur sans observation
            "0,  1,  0",
        })
        @DisplayName("une mesure hors de [0, 1] ou incohérente avec ses observations est refusée")
        void refusees(long numerateur, long denominateur, long observations) {
            assertThatThrownBy(() -> new Mesure(numerateur, denominateur, observations))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
