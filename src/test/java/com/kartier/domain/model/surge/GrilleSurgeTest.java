package com.kartier.domain.model.surge;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Paliers du surge pricing (#14) : ratio demandes / prestataires strictement supérieur à 3 → ×1,25, à 5 → ×1,50,
 * à 10 → ×2,00, plafond ×2,50. Chaque palier est testé à sa borne exacte (pas de majoration) et juste au-dessus ;
 * toutes les comparaisons sont exactes, sans virgule flottante.
 */
class GrilleSurgeTest {

    private static final GrilleSurge REFERENCE = GrilleSurge.REFERENCE;

    @Nested
    @DisplayName("grille de référence de l'issue")
    class GrilleDeReference {

        @Test
        @DisplayName("trois paliers stricts 3 / 5 / 10 → ×1,25 / ×1,50 / ×2,00, plafond ×2,50")
        void contenu() {
            assertThat(REFERENCE.paliers()).containsExactly(
                new PalierSurge(new BigDecimal("3"), new BigDecimal("1.25")),
                new PalierSurge(new BigDecimal("5"), new BigDecimal("1.50")),
                new PalierSurge(new BigDecimal("10"), new BigDecimal("2.00")));
            assertThat(REFERENCE.plafond()).isEqualByComparingTo("2.50");
        }

        @ParameterizedTest(name = "{0} demandes pour 1 prestataire : palier {1}, ×{2}")
        @CsvSource({
            "0,     0, 1.00",
            "1,     0, 1.00",
            "3,     0, 1.00",
            "4,     1, 1.25",
            "5,     1, 1.25",
            "6,     2, 1.50",
            "10,    2, 1.50",
            "11,    3, 2.00",
            "1000,  3, 2.00",
        })
        @DisplayName("un prestataire : chaque palier à sa borne exacte (sans effet) et juste au-dessus")
        void bornesEntieres(long demandes, int palier, String multiplicateur) {
            MajorationSurge majoration = REFERENCE.majorationPour(demandes, 1);

            assertThat(majoration.palier()).isEqualTo(palier);
            assertThat(majoration.multiplicateur()).isEqualTo(new BigDecimal(multiplicateur));
            assertThat(majoration.plafonne()).isFalse();
        }

        @ParameterizedTest(name = "{0} demandes pour {1} prestataires : palier {2}, ×{3}")
        @CsvSource({
            "6,  2, 0, 1.00",
            "7,  2, 1, 1.25",
            "9,  3, 0, 1.00",
            "10, 3, 1, 1.25",
            "10, 2, 1, 1.25",
            "11, 2, 2, 1.50",
            "15, 3, 1, 1.25",
            "16, 3, 2, 1.50",
            "20, 2, 2, 1.50",
            "21, 2, 3, 2.00",
            "30, 3, 2, 1.50",
            "31, 3, 3, 2.00",
            "300, 100, 0, 1.00",
            "301, 100, 1, 1.25",
        })
        @DisplayName("ratios non entiers : le palier dépend du ratio exact, pas d'un ratio arrondi")
        void bornesFractionnaires(long demandes, long prestataires, int palier, String multiplicateur) {
            MajorationSurge majoration = REFERENCE.majorationPour(demandes, prestataires);

            assertThat(majoration.palier()).isEqualTo(palier);
            assertThat(majoration.multiplicateur()).isEqualTo(new BigDecimal(multiplicateur));
        }

        @Test
        @DisplayName("arithmétique exacte : 3 × 10^18 + 1 demandes pour 10^18 prestataires dépassent 3 (un double y verrait 3)")
        void exactSurDeGrandsNombres() {
            long prestataires = 1_000_000_000_000_000_000L;
            long demandes = 3 * prestataires + 1;
            assertThat((double) demandes / prestataires).as("le calcul en double perd l'unité").isEqualTo(3.0);

            MajorationSurge majoration = REFERENCE.majorationPour(demandes, prestataires);

            assertThat(majoration.palier()).isEqualTo(1);
            assertThat(majoration.multiplicateur()).isEqualTo(new BigDecimal("1.25"));
        }

        @Test
        @DisplayName("le multiplicateur est toujours au centième (1.00, 1.25, 1.50, 2.00)")
        void multiplicateurAuCentieme() {
            for (long demandes : new long[] {0, 4, 6, 11}) {
                assertThat(REFERENCE.majorationPour(demandes, 1).multiplicateur().scale()).isEqualTo(2);
            }
        }
    }

    @Nested
    @DisplayName("aucun prestataire disponible")
    class ZeroPrestataire {

        @ParameterizedTest(name = "{0} demandes, aucun prestataire : ratio {1}, palier {2}, ×{3}")
        @CsvSource({
            "0,  0.00,  0, 1.00",
            "1,  1.00,  0, 1.00",
            "3,  3.00,  0, 1.00",
            "4,  4.00,  1, 1.25",
            "6,  6.00,  2, 1.50",
            "11, 11.00, 3, 2.00",
        })
        @DisplayName("jamais de division par zéro : le ratio est compté comme pour un seul prestataire")
        void commeUnSeulPrestataire(long demandes, String ratio, int palier, String multiplicateur) {
            MajorationSurge majoration = REFERENCE.majorationPour(demandes, 0);

            assertThat(majoration.ratio()).isEqualTo(new BigDecimal(ratio));
            assertThat(majoration.palier()).isEqualTo(palier);
            assertThat(majoration.multiplicateur()).isEqualTo(new BigDecimal(multiplicateur));
            assertThat(majoration).isEqualTo(REFERENCE.majorationPour(demandes, 1));
        }
    }

    @Nested
    @DisplayName("ratio affiché")
    class RatioAffiche {

        @ParameterizedTest(name = "{0} / {1} → {2}")
        @CsvSource({
            "0,  1, 0.00",
            "1,  3, 0.34",
            "2,  3, 0.67",
            "9,  3, 3.00",
            "10, 3, 3.34",
            "7,  2, 3.50",
            "21, 2, 10.50",
            "304, 101, 3.01",
        })
        @DisplayName("au centième supérieur : un ratio exact au-dessus d'un seuil ne s'affiche jamais égal au seuil")
        void centiemeSuperieur(long demandes, long prestataires, String ratio) {
            assertThat(REFERENCE.majorationPour(demandes, prestataires).ratio()).isEqualTo(new BigDecimal(ratio));
        }

        @Test
        @DisplayName("cohérent avec les paliers jusqu'à 400 prestataires : le ratio affiché dépasse un seuil si et seulement si un palier le franchit")
        void coherentAvecLesPaliers() {
            for (long prestataires = 1; prestataires <= 400; prestataires++) {
                for (PalierSurge palier : REFERENCE.paliers()) {
                    long seuil = palier.ratioSuperieurA().longValueExact() * prestataires;
                    for (long demandes = seuil - 2; demandes <= seuil + 2; demandes++) {
                        MajorationSurge majoration = REFERENCE.majorationPour(demandes, prestataires);
                        boolean affichePlusQueLeSeuil = majoration.ratio().compareTo(palier.ratioSuperieurA()) > 0;
                        boolean palierFranchi = majoration.multiplicateur().compareTo(palier.multiplicateur()) >= 0;
                        assertThat(affichePlusQueLeSeuil)
                            .as("%d / %d : ratio affiché %s, ×%s", demandes, prestataires, majoration.ratio(), majoration.multiplicateur())
                            .isEqualTo(palierFranchi);
                    }
                }
            }
        }
    }

    @Nested
    @DisplayName("monotonie et plafond")
    class MonotonieEtPlafond {

        @Test
        @DisplayName("plus de demandes ne baisse jamais le multiplicateur, plus de prestataires ne l'augmente jamais, plafond jamais dépassé")
        void monotone() {
            for (long prestataires = 0; prestataires <= 15; prestataires++) {
                for (long demandes = 0; demandes <= 200; demandes++) {
                    BigDecimal multiplicateur = REFERENCE.majorationPour(demandes, prestataires).multiplicateur();
                    assertThat(REFERENCE.majorationPour(demandes + 1, prestataires).multiplicateur())
                        .as("%d+1 demandes, %d prestataires", demandes, prestataires)
                        .isGreaterThanOrEqualTo(multiplicateur);
                    assertThat(REFERENCE.majorationPour(demandes, prestataires + 1).multiplicateur())
                        .as("%d demandes, %d+1 prestataires", demandes, prestataires)
                        .isLessThanOrEqualTo(multiplicateur);
                    assertThat(multiplicateur).isBetween(BigDecimal.ONE, REFERENCE.plafond());
                }
            }
        }

        @Test
        @DisplayName("plafond inatteignable avec la grille de l'issue, appliqué à une grille future : ×3,00 ramené à ×2,50")
        void plafondAppliqueAUnPalierAuDessus() {
            GrilleSurge future = new GrilleSurge(List.of(
                new PalierSurge(new BigDecimal("3"), new BigDecimal("1.25")),
                new PalierSurge(new BigDecimal("20"), new BigDecimal("3.00"))), new BigDecimal("2.50"));

            MajorationSurge auDela = future.majorationPour(21, 1);
            assertThat(auDela.palier()).isEqualTo(2);
            assertThat(auDela.multiplicateur()).isEqualTo(new BigDecimal("2.50"));
            assertThat(auDela.plafonne()).isTrue();

            MajorationSurge aLaBorne = future.majorationPour(20, 1);
            assertThat(aLaBorne.palier()).isEqualTo(1);
            assertThat(aLaBorne.multiplicateur()).isEqualTo(new BigDecimal("1.25"));
            assertThat(aLaBorne.plafonne()).isFalse();
        }

        @Test
        @DisplayName("palier égal au plafond : appliqué tel quel, non signalé comme plafonné")
        void palierEgalAuPlafond() {
            GrilleSurge grille = new GrilleSurge(List.of(new PalierSurge(new BigDecimal("3"), new BigDecimal("2.5"))),
                new BigDecimal("2.50"));

            MajorationSurge majoration = grille.majorationPour(4, 1);

            assertThat(majoration.multiplicateur()).isEqualTo(new BigDecimal("2.50"));
            assertThat(majoration.plafonne()).isFalse();
        }

        @Test
        @DisplayName("plafond sous le premier palier : tout palier franchi est ramené au plafond")
        void plafondBas() {
            GrilleSurge grille = new GrilleSurge(REFERENCE.paliers(), new BigDecimal("1.10"));

            assertThat(grille.majorationPour(3, 1).multiplicateur()).isEqualTo(new BigDecimal("1.00"));
            assertThat(grille.majorationPour(3, 1).plafonne()).isFalse();
            assertThat(grille.majorationPour(4, 1).multiplicateur()).isEqualTo(new BigDecimal("1.10"));
            assertThat(grille.majorationPour(4, 1).plafonne()).isTrue();
            assertThat(grille.majorationPour(11, 1).multiplicateur()).isEqualTo(new BigDecimal("1.10"));
            assertThat(grille.majorationPour(11, 1).palier()).isEqualTo(3);
        }

        @Test
        @DisplayName("grille sans palier : jamais de majoration")
        void sansPalier() {
            GrilleSurge grille = new GrilleSurge(List.of(), new BigDecimal("2.50"));

            assertThat(grille.majorationPour(1_000, 0).multiplicateur()).isEqualTo(new BigDecimal("1.00"));
            assertThat(grille.majorationPour(1_000, 0).palier()).isZero();
        }
    }

    @Nested
    @DisplayName("grille invalide : refusée à la construction")
    class GrilleInvalide {

        @Test
        @DisplayName("seuils non strictement croissants")
        void seuilsNonCroissants() {
            assertThatThrownBy(() -> grille(palier("5", "1.25"), palier("5", "1.50")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> grille(palier("5", "1.25"), palier("3", "1.50")))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("multiplicateurs non strictement croissants : un ratio plus élevé ne peut pas majorer moins")
        void multiplicateursNonCroissants() {
            assertThatThrownBy(() -> grille(palier("3", "1.50"), palier("5", "1.50")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> grille(palier("3", "1.50"), palier("5", "1.25")))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("palier qui ne majore pas (×1,00 ou moins) ou seuil négatif")
        void palierSansMajoration() {
            assertThatThrownBy(() -> palier("3", "1.00")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> palier("3", "0.80")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> palier("-1", "1.25")).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("plus de deux décimales (seuil ou multiplicateur) : le ratio affiché au centième ne serait plus cohérent")
        void auCentiemePres() {
            assertThatThrownBy(() -> palier("3.005", "1.25")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> palier("3", "1.255")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new GrilleSurge(List.of(), new BigDecimal("2.505")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThat(palier("3.50", "1.250")).isEqualTo(palier("3.5", "1.25"));
        }

        @Test
        @DisplayName("plafond sous ×1,00 ; valeurs absentes")
        void plafondEtAbsences() {
            assertThatThrownBy(() -> new GrilleSurge(List.of(), new BigDecimal("0.99")))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new GrilleSurge(List.of(), null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new GrilleSurge(null, BigDecimal.ONE)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new PalierSurge(null, BigDecimal.TEN)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new PalierSurge(BigDecimal.TEN, null)).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("la liste des paliers est copiée : la modifier ensuite ne change pas la grille")
        void copieDefensive() {
            List<PalierSurge> paliers = new ArrayList<>(List.of(palier("3", "1.25")));
            GrilleSurge grille = new GrilleSurge(paliers, new BigDecimal("2.50"));

            paliers.add(palier("5", "1.50"));

            assertThat(grille.paliers()).hasSize(1);
            assertThatThrownBy(() -> grille.paliers().add(palier("9", "1.90")))
                .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        @DisplayName("nombre de demandes ou de prestataires négatif")
        void comptesNegatifs() {
            assertThatThrownBy(() -> REFERENCE.majorationPour(-1, 1)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> REFERENCE.majorationPour(1, -1)).isInstanceOf(IllegalArgumentException.class);
        }

        private static GrilleSurge grille(PalierSurge... paliers) {
            return new GrilleSurge(List.of(paliers), new BigDecimal("2.50"));
        }
    }

    private static PalierSurge palier(String seuil, String multiplicateur) {
        return new PalierSurge(new BigDecimal(seuil), new BigDecimal(multiplicateur));
    }
}
