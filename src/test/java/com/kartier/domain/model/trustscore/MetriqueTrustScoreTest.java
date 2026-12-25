package com.kartier.domain.model.trustscore;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** Les cinq métriques de l'issue #6 et leurs poids : la formule de référence, figée ici. */
class MetriqueTrustScoreTest {

    @Test
    @DisplayName("les poids nominaux somment exactement à 100 %")
    void poidsSommentACent() {
        int somme = Arrays.stream(MetriqueTrustScore.values()).mapToInt(MetriqueTrustScore::poids).sum();

        assertThat(somme).isEqualTo(100);
    }

    @ParameterizedTest(name = "{0} : {1} %, comportementale = {2}")
    @CsvSource({
        "NOTE,          30, true",
        "COMPLETION,    25, true",
        "TEMPS_REPONSE, 15, true",
        "VERIFICATION,  15, false",
        "LITIGES,       15, true",
    })
    @DisplayName("chaque métrique a le poids de la formule de l'issue #6 ; seule la vérification ne mesure pas l'activité")
    void poidsEtNature(MetriqueTrustScore metrique, int poids, boolean comportementale) {
        assertThat(metrique.poids()).isEqualTo(poids);
        assertThat(metrique.estComportementale()).isEqualTo(comportementale);
    }

    @Test
    @DisplayName("l'ordre des métriques est celui de la formule (ordre de la réponse JSON)")
    void ordre() {
        assertThat(MetriqueTrustScore.values()).containsExactly(
            MetriqueTrustScore.NOTE,
            MetriqueTrustScore.COMPLETION,
            MetriqueTrustScore.TEMPS_REPONSE,
            MetriqueTrustScore.VERIFICATION,
            MetriqueTrustScore.LITIGES);
    }
}
