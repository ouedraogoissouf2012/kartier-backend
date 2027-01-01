package com.kartier.domain.model.matching;

import com.kartier.domain.exception.RayonRechercheInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rayon de la recherche (#13, bornes #33, ADR 0014) : celui qui borne les candidats et normalise la distance. Un rayon
 * vaut plus de 0 km et au plus {@value RayonRecherche#MAX_KM} km ; toute autre valeur est refusée, jamais remplacée.
 */
class RayonRechercheTest {

    @ParameterizedTest(name = "rayon {0} km")
    @ValueSource(doubles = {Double.MIN_VALUE, 0.001, 0.2, 5.0, 12.5, 49.999999, 50.0})
    @DisplayName("rayon dans ]0, 50] : retenu tel quel, bornes comprises (50) ou non (0)")
    void dansLesBornes(double km) {
        assertThat(new RayonRecherche(km).km()).isEqualTo(km);
    }

    @ParameterizedTest(name = "rayon {0}")
    @ValueSource(doubles = {0.0, -0.0, -Double.MIN_VALUE, -3.0, 50.000001, 51.0, 20015.0, Double.MAX_VALUE, -Double.MAX_VALUE,
        Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    @DisplayName("rayon nul, négatif, au-delà de 50 km ou non fini : refusé (400), sans renvoyer la valeur reçue")
    void horsDesBornes(double km) {
        assertThatThrownBy(() -> new RayonRecherche(km))
            .isInstanceOf(RayonRechercheInvalideException.class)
            .hasMessage("Rayon de recherche invalide : un nombre de kilomètres supérieur à 0 et d'au plus 50 est attendu");
    }

    @Test
    @DisplayName("la borne juste au-delà de 50 km est refusée : le maximum est inclus, rien au-dessus")
    void justeAuDelaDuMaximum() {
        assertThat(new RayonRecherche(RayonRecherche.MAX_KM).km()).isEqualTo(50.0);
        assertThatThrownBy(() -> new RayonRecherche(Math.nextUp(RayonRecherche.MAX_KM)))
            .isInstanceOf(RayonRechercheInvalideException.class);
    }

    @Test
    @DisplayName("rayon par défaut du paramètre de la recherche : 5 km, dans les bornes")
    void parDefaut() {
        assertThat(RayonRecherche.PAR_DEFAUT_KM).isEqualTo(5.0);
        assertThat(new RayonRecherche(RayonRecherche.PAR_DEFAUT_KM).km()).isEqualTo(5.0);
    }
}
