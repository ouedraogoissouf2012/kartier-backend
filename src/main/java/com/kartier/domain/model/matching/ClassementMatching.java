package com.kartier.domain.model.matching;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Ordre des résultats d'une recherche (#13) : total, stable et reproductible à partir des seuls champs publiés.
 * <ol>
 *   <li>score publié (au dixième), du plus haut au plus bas ;</li>
 *   <li>à score égal, le plus proche d'abord (la distance est la métrique la plus lourde) ;</li>
 *   <li>à distance égale (même quartier), l'identifiant du service dans l'ordre lexicographique de sa forme textuelle
 *       — celle du JSON, et non l'ordre de {@link java.util.UUID#compareTo}, qui compare des entiers signés.</li>
 * </ol>
 * L'ordre ne dépend jamais de l'ordre d'arrivée des candidats. Au plus {@value #RESULTATS_MAX} résultats, les meilleurs.
 */
public final class ClassementMatching {

    /** Nombre maximal de résultats d'une recherche (celui d'avant #13). */
    public static final int RESULTATS_MAX = 50;

    public static final Comparator<ServiceClasse> ORDRE = Comparator
        .comparing((ServiceClasse classe) -> classe.score().score(), Comparator.reverseOrder())
        .thenComparingDouble(classe -> classe.criteres().distanceKm())
        .thenComparing(classe -> classe.service().getId().toString());

    private ClassementMatching() {
    }

    /** Les {@value #RESULTATS_MAX} meilleurs services, dans l'{@link #ORDRE}. */
    public static List<ServiceClasse> classer(Collection<ServiceClasse> services) {
        return services.stream().sorted(ORDRE).limit(RESULTATS_MAX).toList();
    }
}
