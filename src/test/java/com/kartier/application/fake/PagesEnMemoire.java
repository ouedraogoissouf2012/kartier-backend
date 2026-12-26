package com.kartier.application.fake;

import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * Pagination par clé de tri des substituts en mémoire (#32, ADR 0013), écrite indépendamment des adapters, au contrat de
 * leurs requêtes : ordre total par (date, identifiant), page strictement après le curseur, au plus {@code taille}
 * éléments, et le curseur du dernier élément rendu quand il en reste.
 *
 * <p>Les identifiants sont comparés comme PostgreSQL compare deux {@code uuid} (octet par octet, non signés) et non comme
 * {@link UUID#compareTo} (signé) : les deux ordres divergent dès qu'un identifiant commence par un octet ≥ 0x80. Une date
 * absente est refusée : les colonnes de tri sont {@code NOT NULL} en base.
 */
public final class PagesEnMemoire {

    /** Ordre de PostgreSQL sur le type {@code uuid}. */
    public static final Comparator<UUID> ORDRE_UUID_POSTGRESQL = Comparator
        .comparing(UUID::getMostSignificantBits, Long::compareUnsigned)
        .thenComparing(UUID::getLeastSignificantBits, Long::compareUnsigned);

    public enum Sens { CROISSANT, DECROISSANT }

    private PagesEnMemoire() {
    }

    /**
     * La page de {@code elements} demandée par {@code pagination}, dans l'ordre (date, identifiant) du {@code sens} donné.
     */
    public static <T> Tranche<T> page(Collection<T> elements, Function<T, LocalDateTime> date, Function<T, UUID> id,
                                      Sens sens, Pagination pagination) {
        Comparator<Cle> croissant = Comparator.comparing(Cle::date).thenComparing(Cle::id, ORDRE_UUID_POSTGRESQL);
        Comparator<Cle> ordre = sens == Sens.CROISSANT ? croissant : croissant.reversed();
        Function<T, Cle> cle = element -> new Cle(
            Objects.requireNonNull(date.apply(element), "date de tri absente : la colonne est NOT NULL en base"),
            Objects.requireNonNull(id.apply(element), "identifiant absent"));

        List<T> suite = elements.stream()
            .sorted(Comparator.comparing(cle, ordre))
            .filter(element -> pagination.curseur()
                .map(apres -> ordre.compare(cle.apply(element), new Cle(apres.date(), apres.id())) > 0)
                .orElse(true))
            .toList();
        if (suite.size() <= pagination.taille()) {
            return Tranche.derniere(suite);
        }
        List<T> rendus = suite.subList(0, pagination.taille());
        Cle derniere = cle.apply(rendus.get(rendus.size() - 1));
        return new Tranche<>(rendus, new Curseur(derniere.date(), derniere.id()));
    }

    private record Cle(LocalDateTime date, UUID id) {
    }
}
