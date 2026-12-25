package com.kartier.domain.model.trustscore;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Score de confiance d'un prestataire (#6), produit par {@link CalculTrustScore}.
 *
 * @param statut    {@link StatutTrustScore#CALCULE} ou {@link StatutTrustScore#NON_CALCULE}
 * @param score     entier de 0 à 100 si calculé, absent sinon
 * @param metriques le détail des cinq métriques, dans l'ordre de {@link MetriqueTrustScore}
 */
public record TrustScore(StatutTrustScore statut, Integer score, List<ResultatMetrique> metriques) {

    private static final List<MetriqueTrustScore> ORDRE = Arrays.asList(MetriqueTrustScore.values());

    public TrustScore {
        Objects.requireNonNull(statut, "statut");
        metriques = List.copyOf(Objects.requireNonNull(metriques, "metriques"));
        if (!metriques.stream().map(ResultatMetrique::metrique).toList().equals(ORDRE)) {
            throw new IllegalArgumentException("Il faut un résultat par métrique, dans l'ordre " + ORDRE);
        }
        if ((statut == StatutTrustScore.CALCULE) != (score != null)) {
            throw new IllegalArgumentException("Un score existe si et seulement si il est calculé");
        }
        if (score != null && (score < 0 || score > 100)) {
            throw new IllegalArgumentException("Score hors de [0, 100] : " + score);
        }
        if (statut == StatutTrustScore.CALCULE && poidsDisponibles(metriques) == 0) {
            throw new IllegalArgumentException("Un score calculé repose sur au moins une métrique disponible");
        }
    }

    /**
     * Part de la formule réellement couverte par des données : somme des poids nominaux des métriques
     * qui entrent dans le score (de 0 à 100). Vaut 0 quand le score n'est pas calculé.
     */
    public int couverture() {
        return statut == StatutTrustScore.CALCULE ? poidsDisponibles(metriques) : 0;
    }

    /** Le détail d'une métrique. */
    public ResultatMetrique resultatDe(MetriqueTrustScore metrique) {
        return metriques.get(metrique.ordinal());
    }

    private static int poidsDisponibles(List<ResultatMetrique> metriques) {
        return metriques.stream()
            .filter(resultat -> resultat.statut() == StatutMetrique.DISPONIBLE)
            .mapToInt(resultat -> resultat.metrique().poids())
            .sum();
    }
}
