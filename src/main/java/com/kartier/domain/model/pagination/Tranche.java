package com.kartier.domain.model.pagination;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Une page d'une liste (#32, ADR 0013) : ses éléments, dans l'ordre de la liste, et, s'il en reste après eux, le curseur
 * de la page suivante (la position de son dernier élément lu). Sans curseur, c'est la dernière page.
 *
 * @param elements éléments de la page, copiés
 * @param suivant  curseur de la page suivante, ou {@code null} pour la dernière page
 */
public record Tranche<T>(List<T> elements, Curseur suivant) {

    public Tranche {
        elements = List.copyOf(elements);
        if (suivant != null && elements.isEmpty()) {
            throw new IllegalArgumentException("Une page vide n'a pas de suite : le curseur désigne son dernier élément");
        }
    }

    /** La dernière page de la liste (ou la seule) : ses éléments, sans suite. */
    public static <T> Tranche<T> derniere(List<T> elements) {
        return new Tranche<>(elements, null);
    }

    /** Le curseur de la page suivante ; vide sur la dernière page. */
    public Optional<Curseur> curseurSuivant() {
        return Optional.ofNullable(suivant);
    }

    /** La même page, chaque élément transformé, dans le même ordre. */
    public <R> Tranche<R> map(Function<? super T, ? extends R> transformation) {
        Objects.requireNonNull(transformation, "transformation");
        return new Tranche<>(elements.stream().<R>map(transformation).toList(), suivant);
    }

    /**
     * La même page dans l'ordre inverse, même curseur : une liste lue du plus récent au plus ancien, présentée dans l'ordre
     * chronologique (historique des messages).
     */
    public Tranche<T> inversee() {
        return new Tranche<>(elements.reversed(), suivant);
    }
}
