package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.heatmap.ActiviteQuartier;
import com.kartier.domain.model.heatmap.ActiviteQuartiers;
import com.kartier.domain.model.heatmap.DemandesHorsCarte;
import com.kartier.domain.model.heatmap.QuartierCarte;
import com.kartier.domain.model.heatmap.RepartitionNotes;
import com.kartier.domain.vo.GeoLocation;
import com.kartier.infrastructure.persistence.repository.HeatmapJpaRepository;
import com.kartier.infrastructure.persistence.repository.HeatmapJpaRepository.LigneActivite;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Activité des quartiers (#15) : une seule requête, dont les lignes (une par quartier et par catégorie demandée, une par
 * quartier sans demande, une par groupe de demandes hors carte) sont regroupées par quartier.
 */
@ExtendWith(MockitoExtension.class)
class ActiviteQuartiersPersistenceAdapterTest {

    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_000);
    private static final LocalDateTime DEBUT = FIN.minusDays(7);
    private static final UUID ANGRE = UUID.fromString("40000000-0000-0000-0000-000000000001");
    private static final UUID RIVIERA = UUID.fromString("40000000-0000-0000-0000-000000000002");
    private static final UUID YOPOUGON = UUID.fromString("40000000-0000-0000-0000-000000000003");

    @Mock
    private HeatmapJpaRepository repository;

    @InjectMocks
    private ActiviteQuartiersPersistenceAdapter adapter;

    @Test
    @DisplayName("chaque compte à sa place : catégories et notes par quartier, sans coordonnées et hors zone à part")
    void regroupement() {
        when(repository.releverEntre(DEBUT, FIN)).thenReturn(List.of(
            angre("PLOMBERIE", 4L),
            new Ligne(null, null, null, null, null, null, true, "MENAGE", 3L, null, null, null, null, null),
            riviera("CUISINE", 2L),
            new Ligne(null, null, null, null, null, null, false, "PLOMBERIE", 5L, null, null, null, null, null),
            angre("MENAGE", 1L),
            new Ligne(null, null, null, null, null, null, true, "CUISINE", 7L, null, null, null, null, null),
            new Ligne(YOPOUGON, "Yopougon", "Abidjan", 5.34, -4.08, 3.0, null, null, null, null, null, null, null, null),
            new Ligne(null, null, null, null, null, null, false, "AUTRE", 11L, null, null, null, null, null)));

        ActiviteQuartiers activite = adapter.loadEntre(DEBUT, FIN);

        assertThat(activite.quartiers()).containsExactly(
            new ActiviteQuartier(new QuartierCarte(ANGRE, "Angré", "Abidjan", new GeoLocation(5.395, -3.989), 2.0),
                Map.of(CategorieService.PLOMBERIE, 4L, CategorieService.MENAGE, 1L), new RepartitionNotes(1, 2, 3, 4, 5)),
            new ActiviteQuartier(new QuartierCarte(RIVIERA, "Riviera", "Abidjan", new GeoLocation(5.37, -3.965), 1.5),
                Map.of(CategorieService.CUISINE, 2L), RepartitionNotes.AUCUNE),
            new ActiviteQuartier(new QuartierCarte(YOPOUGON, "Yopougon", "Abidjan", new GeoLocation(5.34, -4.08), 3.0),
                Map.of(), RepartitionNotes.AUCUNE));
        assertThat(activite.horsCarte()).isEqualTo(new DemandesHorsCarte(16, 10));
        verify(repository).releverEntre(DEBUT, FIN);
        verifyNoMoreInteractions(repository);
    }

    @Test
    @DisplayName("aucune ligne (ni quartier ni demande) : carte vide")
    void rien() {
        when(repository.releverEntre(DEBUT, FIN)).thenReturn(List.of());

        assertThat(adapter.loadEntre(DEBUT, FIN)).isEqualTo(ActiviteQuartiers.AUCUNE);
    }

    @Test
    @DisplayName("catégorie inconnue en base : erreur franche plutôt qu'une demande perdue")
    void categorieInconnue() {
        when(repository.releverEntre(DEBUT, FIN)).thenReturn(List.of(angre("JARDINAGE_URBAIN", 1L)));

        assertThatThrownBy(() -> adapter.loadEntre(DEBUT, FIN)).isInstanceOf(IllegalArgumentException.class);
    }

    private static Ligne angre(String categorie, Long demandes) {
        // Les notes du quartier sont répétées sur chacune de ses lignes.
        return new Ligne(ANGRE, "Angré", "Abidjan", 5.395, -3.989, 2.0, true, categorie, demandes, 1L, 2L, 3L, 4L, 5L);
    }

    private static Ligne riviera(String categorie, Long demandes) {
        return new Ligne(RIVIERA, "Riviera", "Abidjan", 5.37, -3.965, 1.5, true, categorie, demandes,
            null, null, null, null, null);
    }

    /** Ligne telle que la rend la requête : colonnes du quartier absentes hors carte, notes absentes sans note. */
    private record Ligne(UUID quartierId, String nom, String ville, Double latitude, Double longitude, Double rayonKm,
                         Boolean localisee, String categorie, Long demandes,
                         Long note1, Long note2, Long note3, Long note4, Long note5) implements LigneActivite {

        @Override
        public UUID getQuartierId() {
            return quartierId;
        }

        @Override
        public String getNom() {
            return nom;
        }

        @Override
        public String getVille() {
            return ville;
        }

        @Override
        public Double getLatitude() {
            return latitude;
        }

        @Override
        public Double getLongitude() {
            return longitude;
        }

        @Override
        public Double getRayonKm() {
            return rayonKm;
        }

        @Override
        public Boolean getLocalisee() {
            return localisee;
        }

        @Override
        public String getCategorie() {
            return categorie;
        }

        @Override
        public Long getDemandes() {
            return demandes;
        }

        @Override
        public Long getNote1() {
            return note1;
        }

        @Override
        public Long getNote2() {
            return note2;
        }

        @Override
        public Long getNote3() {
            return note3;
        }

        @Override
        public Long getNote4() {
            return note4;
        }

        @Override
        public Long getNote5() {
            return note5;
        }
    }
}
