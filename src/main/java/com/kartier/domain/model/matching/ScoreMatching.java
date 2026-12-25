package com.kartier.domain.model.matching;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Score de matching d'un service pour une recherche (#13), produit par {@link CalculMatchingScore}.
 *
 * @param score     en points de [0, 100], au dixième : c'est la valeur publiée, et celle qui ordonne les résultats
 * @param metriques le détail des quatre métriques, dans l'ordre de {@link MetriqueMatching}
 */
public record ScoreMatching(BigDecimal score, List<ResultatMetriqueMatching> metriques) {

    private static final List<MetriqueMatching> ORDRE = Arrays.asList(MetriqueMatching.values());
    private static final BigDecimal CENT = BigDecimal.valueOf(100);

    public ScoreMatching {
        Objects.requireNonNull(score, "score");
        score = ResultatMetriqueMatching.PourcentageAuDixieme.exiger(score, "Score de matching");
        if (score.signum() < 0 || score.compareTo(CENT) > 0) {
            throw new IllegalArgumentException("Score de matching hors de [0, 100] : " + score);
        }
        metriques = List.copyOf(Objects.requireNonNull(metriques, "metriques"));
        if (!metriques.stream().map(ResultatMetriqueMatching::metrique).toList().equals(ORDRE)) {
            throw new IllegalArgumentException("Il faut un résultat par métrique, dans l'ordre " + ORDRE);
        }
    }

    /** Le détail d'une métrique. */
    public ResultatMetriqueMatching resultatDe(MetriqueMatching metrique) {
        return metriques.get(metrique.ordinal());
    }
}
