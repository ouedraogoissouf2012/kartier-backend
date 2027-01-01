package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.data.domain.Limit;

import java.util.List;
import java.util.function.Function;

/**
 * Lecture d'une page par clé de tri (#32, ADR 0013), commune aux adapters des listes. Chaque requête lit au plus
 * {@code taille + 1} lignes, dans l'ordre de la liste et après le curseur : la ligne de plus, jamais rendue, dit seule s'il
 * reste une page, sans requête de comptage. La page tient donc en <b>une</b> instruction SQL, la première comme les
 * suivantes.
 *
 * <p>Forme de la requête d'une page suivante, dans le sens de la liste :
 * {@code date <= :date AND (date < :date OR (date = :date AND id < :id)) ORDER BY date DESC, id DESC}. La première
 * condition ne change pas le résultat ; sans elle, PostgreSQL ne fait de la position qu'un filtre et relit, pour une page
 * profonde, toutes les lignes qui la précèdent dans l'index (mesuré sur 100 000 messages : 49 999 lignes lues puis
 * écartées) ; avec elle, la lecture de l'index commence à la position. {@code RequetesDePageTest} en fait une règle.
 */
final class Tranches {

    private Tranches() {
    }

    /** Nombre de lignes à lire pour une page : sa taille, plus une pour savoir s'il en reste. */
    static Limit limite(Pagination pagination) {
        return Limit.of(pagination.taille() + 1);
    }

    /**
     * La page formée des lignes {@code lues} par une requête bornée par {@link #limite}.
     *
     * @param lues        lignes lues, dans l'ordre de la liste, au plus {@code taille + 1}
     * @param position    clé de tri d'une ligne (date, identifiant), celle que compare la requête suivante
     * @param versDomaine traduction d'une ligne
     * @throws IllegalStateException si la requête a lu plus de {@code taille + 1} lignes : elle n'était pas bornée
     */
    static <L, D> Tranche<D> de(List<L> lues, Pagination pagination, Function<L, Curseur> position,
                                Function<L, D> versDomaine) {
        int taille = pagination.taille();
        if (lues.size() > taille + 1) {
            throw new IllegalStateException("Requête de page non bornée : " + lues.size() + " lignes lues pour une page de "
                + taille);
        }
        if (lues.size() <= taille) {
            return Tranche.derniere(lues.stream().map(versDomaine).toList());
        }
        List<L> rendues = lues.subList(0, taille);
        return new Tranche<>(rendues.stream().map(versDomaine).toList(), position.apply(rendues.get(taille - 1)));
    }
}
