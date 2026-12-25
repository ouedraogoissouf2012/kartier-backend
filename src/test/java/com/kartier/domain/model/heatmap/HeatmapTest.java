package com.kartier.domain.model.heatmap;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.vo.GeoLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Heatmap des demandes (#15) : les cellules de tous les quartiers, la fenêtre, la date du calcul et sa validité. */
class HeatmapTest {

    private static final LocalDateTime CALCULE_LE = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_000);
    private static final LocalDateTime VALABLE_JUSQUA = CALCULE_LE.plusHours(1);

    private static final QuartierCarte ANGRE = quartier("10000000-0000-0000-0000-000000000002", "Angré");
    private static final QuartierCarte RIVIERA = quartier("10000000-0000-0000-0000-000000000003", "Riviera");
    private static final QuartierCarte YOPOUGON = quartier("10000000-0000-0000-0000-000000000004", "Yopougon");
    private static final QuartierCarte ADJAME_A = quartier("f0000000-0000-0000-0000-000000000005", "Adjamé");
    private static final QuartierCarte ADJAME_B = quartier("00000000-0000-0000-0000-000000000006", "Adjamé");

    @Test
    @DisplayName("fenêtre [calculeLe − durée de la période, calculeLe], validité, couverture des demandes")
    void fenetreEtCouverture() {
        Heatmap heatmap = Heatmap.calculer(PeriodeHeatmap.TRENTE_JOURS, CALCULE_LE, VALABLE_JUSQUA, new ActiviteQuartiers(
            List.of(activite(ANGRE, 4), activite(RIVIERA, 3)), new DemandesHorsCarte(2, 5)));

        assertThat(heatmap.periode()).isEqualTo(PeriodeHeatmap.TRENTE_JOURS);
        assertThat(heatmap.debut()).isEqualTo(LocalDateTime.of(2026, 11, 25, 10, 0, 0, 123_456_000));
        assertThat(heatmap.calculeLe()).isEqualTo(CALCULE_LE);
        assertThat(heatmap.valableJusqua()).isEqualTo(VALABLE_JUSQUA);
        assertThat(heatmap.horsCarte()).isEqualTo(new DemandesHorsCarte(2, 5));
        assertThat(heatmap.demandesRattachees()).isEqualTo(7);
        assertThat(heatmap.demandesTotal()).isEqualTo(14);
    }

    @Test
    @DisplayName("quartiers du plus demandé au moins demandé, puis par nom, puis par identifiant : ordre déterministe")
    void ordreDesQuartiers() {
        Heatmap heatmap = Heatmap.calculer(PeriodeHeatmap.SEPT_JOURS, CALCULE_LE, VALABLE_JUSQUA, new ActiviteQuartiers(
            List.of(activite(YOPOUGON, 0), activite(ADJAME_A, 2), activite(RIVIERA, 2), activite(ANGRE, 9), activite(ADJAME_B, 2)),
            DemandesHorsCarte.AUCUNE));

        assertThat(heatmap.quartiers()).extracting(cellule -> cellule.quartier().id())
            .containsExactly(ANGRE.id(), ADJAME_B.id(), ADJAME_A.id(), RIVIERA.id(), YOPOUGON.id());
    }

    @Test
    @DisplayName("aucun quartier dans le référentiel : carte vide, la couverture reste comptée")
    void sansQuartier() {
        Heatmap heatmap = Heatmap.calculer(PeriodeHeatmap.SEPT_JOURS, CALCULE_LE, VALABLE_JUSQUA,
            new ActiviteQuartiers(List.of(), new DemandesHorsCarte(1, 3)));

        assertThat(heatmap.quartiers()).isEmpty();
        assertThat(heatmap.demandesTotal()).isEqualTo(4);
    }

    @Test
    @DisplayName("la liste des quartiers ne se modifie pas")
    void immuable() {
        Heatmap heatmap = Heatmap.calculer(PeriodeHeatmap.SEPT_JOURS, CALCULE_LE, VALABLE_JUSQUA,
            new ActiviteQuartiers(List.of(activite(ANGRE, 1)), DemandesHorsCarte.AUCUNE));

        assertThatThrownBy(() -> heatmap.quartiers().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Nested
    @DisplayName("invariants")
    class Invariants {

        @Test
        @DisplayName("début qui ne correspond pas à la période")
        void debut() {
            assertThatThrownBy(() -> new Heatmap(PeriodeHeatmap.SEPT_JOURS, CALCULE_LE.minusDays(30), CALCULE_LE,
                VALABLE_JUSQUA, List.of(), DemandesHorsCarte.AUCUNE))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("validité qui ne suit pas strictement le calcul")
        void validite() {
            assertThatThrownBy(() -> new Heatmap(PeriodeHeatmap.SEPT_JOURS, CALCULE_LE.minusDays(7), CALCULE_LE,
                CALCULE_LE, List.of(), DemandesHorsCarte.AUCUNE))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("un quartier présent deux fois")
        void doublon() {
            CelluleHeatmap cellule = CelluleHeatmap.de(activite(ANGRE, 1));
            assertThatThrownBy(() -> new Heatmap(PeriodeHeatmap.SEPT_JOURS, CALCULE_LE.minusDays(7), CALCULE_LE,
                VALABLE_JUSQUA, List.of(cellule, cellule), DemandesHorsCarte.AUCUNE))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ActiviteQuartiers(List.of(activite(ANGRE, 1), activite(ANGRE, 2)), DemandesHorsCarte.AUCUNE))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("quartiers hors de l'ordre publié")
        void ordre() {
            assertThatThrownBy(() -> new Heatmap(PeriodeHeatmap.SEPT_JOURS, CALCULE_LE.minusDays(7), CALCULE_LE,
                VALABLE_JUSQUA, List.of(CelluleHeatmap.de(activite(ANGRE, 1)), CelluleHeatmap.de(activite(RIVIERA, 2))),
                DemandesHorsCarte.AUCUNE))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("demandes hors carte négatives")
        void horsCarte() {
            assertThatThrownBy(() -> new DemandesHorsCarte(-1, 0)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new DemandesHorsCarte(0, -1)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    private static ActiviteQuartier activite(QuartierCarte quartier, long menage) {
        return new ActiviteQuartier(quartier, menage == 0 ? Map.of() : Map.of(CategorieService.MENAGE, menage),
            RepartitionNotes.AUCUNE);
    }

    private static QuartierCarte quartier(String id, String nom) {
        return new QuartierCarte(UUID.fromString(id), nom, "Abidjan", new GeoLocation(5.35, -4.0), 2.0);
    }
}
