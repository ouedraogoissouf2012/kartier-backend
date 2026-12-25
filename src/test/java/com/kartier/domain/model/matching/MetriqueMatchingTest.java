package com.kartier.domain.model.matching;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** Les quatre métriques du score de matching (#13) et leurs poids, ceux de l'issue. */
class MetriqueMatchingTest {

    @Test
    @DisplayName("distance 35, trust 25, disponibilité 20, historique 20 : dans l'ordre de la formule, 100 au total")
    void poidsDeLIssue() {
        assertThat(MetriqueMatching.values()).containsExactly(
            MetriqueMatching.DISTANCE, MetriqueMatching.TRUST_SCORE, MetriqueMatching.DISPONIBILITE, MetriqueMatching.HISTORIQUE);
        assertThat(Arrays.stream(MetriqueMatching.values()).mapToInt(MetriqueMatching::poids))
            .containsExactly(35, 25, 20, 20);
        assertThat(Arrays.stream(MetriqueMatching.values()).mapToInt(MetriqueMatching::poids).sum()).isEqualTo(100);
    }
}
