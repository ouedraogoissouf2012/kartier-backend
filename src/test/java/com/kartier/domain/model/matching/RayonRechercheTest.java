package com.kartier.domain.model.matching;

import com.kartier.domain.exception.RayonRechercheInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Rayon de la recherche (#13) : celui qui borne les candidats et normalise la distance. */
class RayonRechercheTest {

    @Test
    @DisplayName("un rayon positif est retenu tel quel")
    void positif() {
        assertThat(RayonRecherche.demande(12.5).km()).isEqualTo(12.5);
        assertThat(RayonRecherche.demande(0.2).km()).isEqualTo(0.2);
    }

    @ParameterizedTest(name = "rayon {0} : 5 km")
    @ValueSource(doubles = {0.0, -0.0, -3.0})
    @DisplayName("rayon nul ou négatif : 5 km par défaut, comme avant #13")
    void parDefaut(double rayon) {
        assertThat(RayonRecherche.demande(rayon).km()).isEqualTo(RayonRecherche.PAR_DEFAUT_KM).isEqualTo(5.0);
    }

    @ParameterizedTest(name = "rayon {0} : refusé")
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    @DisplayName("rayon non fini : refusé (400), il ne peut normaliser aucune distance")
    void nonFini(double rayon) {
        assertThatThrownBy(() -> RayonRecherche.demande(rayon))
            .isInstanceOf(RayonRechercheInvalideException.class)
            .hasMessage("Rayon de recherche invalide : un nombre fini de kilomètres est attendu");
    }

    @Test
    @DisplayName("construit directement, un rayon doit être fini et strictement positif")
    void constructionDirecte() {
        assertThatThrownBy(() -> new RayonRecherche(0.0)).isInstanceOf(RayonRechercheInvalideException.class);
        assertThatThrownBy(() -> new RayonRecherche(Double.NaN)).isInstanceOf(RayonRechercheInvalideException.class);
        assertThat(new RayonRecherche(3.0).km()).isEqualTo(3.0);
    }
}
