package com.kartier.domain.model.cohorte;

import com.kartier.domain.exception.PlageCohortesInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Plage des cohortes d'une requête (#17) : des mois d'inscription consécutifs, du plus ancien au plus récent, 24 au plus,
 * jamais après le mois en cours ; par défaut les 12 derniers mois, mois en cours compris.
 */
class PlageCohortesTest {

    private static final YearMonth DECEMBRE_2026 = YearMonth.of(2026, 12);

    @Nested
    @DisplayName("résolution des valeurs par défaut")
    class Resolution {

        @Test
        @DisplayName("aucun mois donné : les 12 derniers mois, mois en cours compris")
        void parDefaut() {
            assertThat(PlageCohortes.resoudre(null, null, DECEMBRE_2026))
                .isEqualTo(new PlageCohortes(YearMonth.of(2026, 1), DECEMBRE_2026));
        }

        @Test
        @DisplayName("seulement jusqua : les 12 mois qui finissent à jusqua")
        void seulementJusqua() {
            assertThat(PlageCohortes.resoudre(null, YearMonth.of(2026, 6), DECEMBRE_2026))
                .isEqualTo(new PlageCohortes(YearMonth.of(2025, 7), YearMonth.of(2026, 6)));
        }

        @Test
        @DisplayName("seulement depuis : de depuis au mois en cours")
        void seulementDepuis() {
            assertThat(PlageCohortes.resoudre(YearMonth.of(2026, 3), null, DECEMBRE_2026))
                .isEqualTo(new PlageCohortes(YearMonth.of(2026, 3), DECEMBRE_2026));
        }

        @Test
        @DisplayName("les deux : tels quels, un seul mois compris")
        void lesDeux() {
            assertThat(PlageCohortes.resoudre(YearMonth.of(2025, 2), YearMonth.of(2025, 9), DECEMBRE_2026))
                .isEqualTo(new PlageCohortes(YearMonth.of(2025, 2), YearMonth.of(2025, 9)));
            assertThat(PlageCohortes.resoudre(DECEMBRE_2026, DECEMBRE_2026, DECEMBRE_2026))
                .isEqualTo(new PlageCohortes(DECEMBRE_2026, DECEMBRE_2026));
        }

        @Test
        @DisplayName("le début par défaut ne passe jamais avant le premier mois accepté")
        void debutParDefautBorne() {
            assertThat(PlageCohortes.resoudre(null, YearMonth.of(2000, 6), DECEMBRE_2026))
                .isEqualTo(new PlageCohortes(YearMonth.of(2000, 1), YearMonth.of(2000, 6)));
        }

        @Test
        @DisplayName("jusqua après le mois en cours : refusé (aucune cohorte n'existe encore), même avec depuis")
        void futur() {
            assertThatThrownBy(() -> PlageCohortes.resoudre(null, YearMonth.of(2027, 1), DECEMBRE_2026))
                .isInstanceOf(PlageCohortesInvalideException.class)
                .hasMessage("« jusqua » ne peut pas dépasser le mois en cours");
            assertThatThrownBy(() -> PlageCohortes.resoudre(YearMonth.of(2026, 6), YearMonth.of(2027, 1), DECEMBRE_2026))
                .isInstanceOf(PlageCohortesInvalideException.class)
                .hasMessage("« jusqua » ne peut pas dépasser le mois en cours");
        }

        @Test
        @DisplayName("depuis plus de 24 mois avant le mois en cours, sans jusqua : refusé")
        void depuisTropAncien() {
            assertThat(PlageCohortes.resoudre(YearMonth.of(2025, 1), null, DECEMBRE_2026).nombreDeMois()).isEqualTo(24);
            assertThatThrownBy(() -> PlageCohortes.resoudre(YearMonth.of(2024, 12), null, DECEMBRE_2026))
                .isInstanceOf(PlageCohortesInvalideException.class)
                .hasMessage("Au plus 24 mois de cohortes par requête");
        }

        @Test
        @DisplayName("mois en cours absent : refusé")
        void moisCourantAbsent() {
            assertThatThrownBy(() -> PlageCohortes.resoudre(null, null, null)).isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("règles de la plage")
    class Regles {

        @Test
        @DisplayName("24 mois : acceptée ; 25 : refusée")
        void longueurMaximale() {
            assertThat(new PlageCohortes(YearMonth.of(2025, 1), DECEMBRE_2026).nombreDeMois()).isEqualTo(24);
            assertThatThrownBy(() -> new PlageCohortes(YearMonth.of(2024, 12), DECEMBRE_2026))
                .isInstanceOf(PlageCohortesInvalideException.class)
                .hasMessage("Au plus 24 mois de cohortes par requête");
        }

        @Test
        @DisplayName("depuis après jusqua : refusée")
        void ordre() {
            assertThatThrownBy(() -> new PlageCohortes(YearMonth.of(2026, 5), YearMonth.of(2026, 4)))
                .isInstanceOf(PlageCohortesInvalideException.class)
                .hasMessage("« depuis » ne peut pas suivre « jusqua »");
        }

        @Test
        @DisplayName("janvier 2000 : premier mois accepté ; décembre 1999 : refusé")
        void premierMois() {
            assertThat(PlageCohortes.PREMIER_MOIS).isEqualTo(YearMonth.of(2000, 1));
            assertThat(new PlageCohortes(YearMonth.of(2000, 1), YearMonth.of(2000, 1)).nombreDeMois()).isEqualTo(1);
            assertThatThrownBy(() -> new PlageCohortes(YearMonth.of(1999, 12), YearMonth.of(2000, 1)))
                .isInstanceOf(PlageCohortesInvalideException.class)
                .hasMessage("Aucune cohorte avant 2000-01");
        }

        @Test
        @DisplayName("bornes absentes : refusées")
        void bornesAbsentes() {
            assertThatThrownBy(() -> new PlageCohortes(null, DECEMBRE_2026)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new PlageCohortes(DECEMBRE_2026, null)).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("inscriptions lues sur [1er jour de depuis à minuit, 1er jour du mois qui suit jusqua à minuit[")
        void bornesDesInscriptions() {
            PlageCohortes plage = new PlageCohortes(YearMonth.of(2025, 11), YearMonth.of(2026, 2));

            assertThat(plage.debut()).isEqualTo(LocalDateTime.of(2025, 11, 1, 0, 0));
            assertThat(plage.fin()).isEqualTo(LocalDateTime.of(2026, 3, 1, 0, 0));
        }

        @Test
        @DisplayName("les mois de la plage, du plus ancien au plus récent, à travers le changement d'année")
        void mois() {
            PlageCohortes plage = new PlageCohortes(YearMonth.of(2025, 11), YearMonth.of(2026, 2));

            assertThat(plage.mois()).containsExactly(
                YearMonth.of(2025, 11), YearMonth.of(2025, 12), YearMonth.of(2026, 1), YearMonth.of(2026, 2));
            assertThat(plage.nombreDeMois()).isEqualTo(4);
        }
    }

    @Nested
    @DisplayName("lecture d'un mois écrit AAAA-MM")
    class Lecture {

        @Test
        @DisplayName("absent : aucun mois (valeur par défaut)")
        void absent() {
            assertThat(PlageCohortes.lireMois(null, "depuis")).isNull();
        }

        @Test
        @DisplayName("AAAA-MM : le mois")
        void valide() {
            assertThat(PlageCohortes.lireMois("2026-01", "depuis")).isEqualTo(YearMonth.of(2026, 1));
            assertThat(PlageCohortes.lireMois("1999-12", "jusqua")).isEqualTo(YearMonth.of(1999, 12));
        }

        @ParameterizedTest(name = "« {0} »")
        @EmptySource
        @ValueSource(strings = {" ", "2026-1", "2026-001", "26-01", "2026/01", "2026_01", "202601", "2026-01-01", "+2026-01",
            "-2026-01", "02026-01", "2026-00", "2026-13", " 2026-01", "2026-01 ", "janvier 2026", "2026-1a",
            "٢٠٢٦-٠١", "2026-01<script>"})
        @DisplayName("toute autre écriture : refusée, en nommant le paramètre, sans renvoyer la valeur reçue")
        void invalide(String valeur) {
            assertThatThrownBy(() -> PlageCohortes.lireMois(valeur, "depuis"))
                .isInstanceOf(PlageCohortesInvalideException.class)
                .hasMessage("Mois invalide pour « depuis » : format attendu AAAA-MM (par exemple 2026-01)");
            assertThatThrownBy(() -> PlageCohortes.lireMois(valeur, "jusqua"))
                .isInstanceOf(PlageCohortesInvalideException.class)
                .hasMessage("Mois invalide pour « jusqua » : format attendu AAAA-MM (par exemple 2026-01)");
        }
    }
}
