package com.kartier.domain.model.heatmap;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.vo.GeoLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.kartier.domain.model.CategorieService.AUTRE;
import static com.kartier.domain.model.CategorieService.BABY_SITTING;
import static com.kartier.domain.model.CategorieService.CUISINE;
import static com.kartier.domain.model.CategorieService.ELECTRICITE;
import static com.kartier.domain.model.CategorieService.MENAGE;
import static com.kartier.domain.model.CategorieService.PLOMBERIE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cellule d'un quartier sur la heatmap (#15) : nombre de demandes, répartition par catégorie, catégorie dominante avec
 * départage déterministe, taux de satisfaction.
 */
class CelluleHeatmapTest {

    private static final QuartierCarte ANGRE = new QuartierCarte(
        UUID.fromString("40000000-0000-0000-0000-000000000001"), "Angré", "Abidjan", new GeoLocation(5.39, -3.98), 2.0);

    @Test
    @DisplayName("demandes : somme des catégories ; catégories de la plus demandée à la moins demandée ; dominante : la première")
    void repartition() {
        CelluleHeatmap cellule = CelluleHeatmap.de(activite(Map.of(MENAGE, 2L, PLOMBERIE, 5L, ELECTRICITE, 1L)));

        assertThat(cellule.demandes()).isEqualTo(8);
        assertThat(cellule.categories()).containsExactly(
            new DemandesCategorie(PLOMBERIE, 5), new DemandesCategorie(MENAGE, 2), new DemandesCategorie(ELECTRICITE, 1));
        assertThat(cellule.categorieDominante()).isEqualTo(PLOMBERIE);
        assertThat(cellule.quartier()).isEqualTo(ANGRE);
    }

    @Test
    @DisplayName("égalité : départagée par l'ordre alphabétique du code (CUISINE avant PLOMBERIE), pas par l'ordre de l'énumération")
    void egaliteAlphabetique() {
        // PLOMBERIE est déclarée la première dans CategorieService, CUISINE la dixième : un départage par l'ordre de
        // déclaration donnerait PLOMBERIE.
        CelluleHeatmap cellule = CelluleHeatmap.de(activite(Map.of(PLOMBERIE, 3L, CUISINE, 3L, MENAGE, 1L)));

        assertThat(cellule.categorieDominante()).isEqualTo(CUISINE);
        assertThat(cellule.categories()).containsExactly(
            new DemandesCategorie(CUISINE, 3), new DemandesCategorie(PLOMBERIE, 3), new DemandesCategorie(MENAGE, 1));
    }

    @Test
    @DisplayName("égalité à trois : BABY_SITTING, ELECTRICITE, PLOMBERIE, quel que soit l'ordre de lecture des données")
    void egaliteIndependanteDeLOrdreDeLecture() {
        List<CategorieService> ordre = new ArrayList<>(List.of(PLOMBERIE, ELECTRICITE, BABY_SITTING));
        List<CelluleHeatmap> cellules = new ArrayList<>();
        for (int rotation = 0; rotation < ordre.size(); rotation++) {
            Map<CategorieService, Long> lues = new LinkedHashMap<>();
            for (CategorieService categorie : ordre) {
                lues.put(categorie, 2L);
            }
            cellules.add(CelluleHeatmap.de(activite(lues)));
            ordre.add(ordre.remove(0));
        }

        assertThat(cellules).allSatisfy(cellule -> {
            assertThat(cellule.categorieDominante()).isEqualTo(BABY_SITTING);
            assertThat(cellule.categories()).extracting(DemandesCategorie::categorie)
                .containsExactly(BABY_SITTING, ELECTRICITE, PLOMBERIE);
        });
        assertThat(cellules).containsOnly(cellules.get(0));
    }

    @Test
    @DisplayName("une seule demande : sa catégorie domine")
    void uneSeuleDemande() {
        CelluleHeatmap cellule = CelluleHeatmap.de(activite(Map.of(AUTRE, 1L)));

        assertThat(cellule.demandes()).isEqualTo(1);
        assertThat(cellule.categorieDominante()).isEqualTo(AUTRE);
    }

    @Test
    @DisplayName("quartier sans demande : 0, aucune catégorie, pas de dominante ; il reste sur la carte")
    void sansDemande() {
        CelluleHeatmap cellule = CelluleHeatmap.de(activite(Map.of()));

        assertThat(cellule.demandes()).isZero();
        assertThat(cellule.categories()).isEmpty();
        assertThat(cellule.categorieDominante()).isNull();
        assertThat(cellule.satisfaction().statut()).isEqualTo(StatutSatisfaction.NON_CALCULE);
    }

    @Test
    @DisplayName("satisfaction : mesurée sur les notes du quartier, indépendamment de ses demandes de la période")
    void satisfaction() {
        CelluleHeatmap cellule = CelluleHeatmap.de(
            new ActiviteQuartier(ANGRE, Map.of(), new RepartitionNotes(0, 1, 1, 2, 4)));

        assertThat(cellule.demandes()).isZero();
        assertThat(cellule.satisfaction())
            .isEqualTo(new TauxSatisfaction(StatutSatisfaction.CALCULE, 8, 6L, new BigDecimal("75.0")));
    }

    @Test
    @DisplayName("la répartition renvoyée ne se modifie pas")
    void immuable() {
        CelluleHeatmap cellule = CelluleHeatmap.de(activite(Map.of(MENAGE, 2L)));

        assertThatThrownBy(() -> cellule.categories().add(new DemandesCategorie(CUISINE, 1)))
            .isInstanceOf(UnsupportedOperationException.class);
    }

    @Nested
    @DisplayName("invariants : aucune cellule incohérente ne se construit")
    class Invariants {

        private final TauxSatisfaction aucuneNote = TauxSatisfaction.mesurer(RepartitionNotes.AUCUNE);

        @Test
        @DisplayName("total différent de la somme des catégories")
        void total() {
            assertThatThrownBy(() -> new CelluleHeatmap(ANGRE, 3, List.of(new DemandesCategorie(MENAGE, 2)), MENAGE, aucuneNote))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("dominante qui n'est pas la première de la répartition, ou dominante sans demande")
        void dominante() {
            List<DemandesCategorie> categories = List.of(new DemandesCategorie(PLOMBERIE, 3), new DemandesCategorie(MENAGE, 1));
            assertThatThrownBy(() -> new CelluleHeatmap(ANGRE, 4, categories, MENAGE, aucuneNote))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new CelluleHeatmap(ANGRE, 4, categories, null, aucuneNote))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new CelluleHeatmap(ANGRE, 0, List.of(), MENAGE, aucuneNote))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("répartition hors de l'ordre publié, catégorie en double ou sans demande")
        void repartition() {
            assertThatThrownBy(() -> new CelluleHeatmap(ANGRE, 4,
                List.of(new DemandesCategorie(MENAGE, 1), new DemandesCategorie(PLOMBERIE, 3)), MENAGE, aucuneNote))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new CelluleHeatmap(ANGRE, 4,
                List.of(new DemandesCategorie(PLOMBERIE, 2), new DemandesCategorie(CUISINE, 2)), PLOMBERIE, aucuneNote))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new CelluleHeatmap(ANGRE, 4,
                List.of(new DemandesCategorie(MENAGE, 2), new DemandesCategorie(MENAGE, 2)), MENAGE, aucuneNote))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new DemandesCategorie(MENAGE, 0)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new DemandesCategorie(null, 1)).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("activité : une catégorie relevée a au moins une demande")
        void activite() {
            Map<CategorieService, Long> zero = new EnumMap<>(CategorieService.class);
            zero.put(MENAGE, 0L);
            assertThatThrownBy(() -> new ActiviteQuartier(ANGRE, zero, RepartitionNotes.AUCUNE))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ActiviteQuartier(null, Map.of(), RepartitionNotes.AUCUNE))
                .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("quartier : rayon fini et positif ou nul")
        void quartier() {
            GeoLocation centre = new GeoLocation(5.39, -3.98);
            UUID id = UUID.randomUUID();
            assertThatThrownBy(() -> new QuartierCarte(id, "Angré", "Abidjan", centre, -0.1))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new QuartierCarte(id, "Angré", "Abidjan", centre, Double.NaN))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new QuartierCarte(id, "Angré", "Abidjan", centre, Double.POSITIVE_INFINITY))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new QuartierCarte(null, "Angré", "Abidjan", centre, 2.0))
                .isInstanceOf(NullPointerException.class);
        }
    }

    private static ActiviteQuartier activite(Map<CategorieService, Long> demandes) {
        return new ActiviteQuartier(ANGRE, demandes, RepartitionNotes.AUCUNE);
    }
}
