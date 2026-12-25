package com.kartier.domain.model.heatmap;

import com.kartier.domain.exception.PeriodeHeatmapInvalideException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Périodes de la heatmap des demandes (#15) : un <b>ensemble fermé</b> de fenêtres glissantes qui finissent à l'instant
 * du calcul. Fermé, parce que chaque période est une entrée du cache (clé bornée : trois entrées au plus) et que des
 * cartes de même période se comparent d'un jour à l'autre. Une seule écriture par période ({@code 7j}, pas {@code 7J}
 * ni {@code 7}) : une même carte n'a qu'une adresse.
 *
 * <p>Les durées sont des multiples de 24 heures, appliquées à l'heure locale sans fuseau (dates {@code TIMESTAMP} du
 * schéma) : 7j = les 168 heures qui précèdent le calcul.
 */
public enum PeriodeHeatmap {

    SEPT_JOURS("7j", 7),
    TRENTE_JOURS("30j", 30),
    QUATRE_VINGT_DIX_JOURS("90j", 90);

    private static final String CODES_ACCEPTES = Arrays.stream(values())
        .map(PeriodeHeatmap::code)
        .collect(Collectors.joining(", "));

    private final String code;
    private final Duration duree;

    PeriodeHeatmap(String code, int jours) {
        this.code = code;
        this.duree = Duration.ofDays(jours);
    }

    /**
     * La période écrite {@code code}, à l'identique.
     *
     * @throws PeriodeHeatmapInvalideException pour toute autre écriture, absente ou vide comprise
     */
    public static PeriodeHeatmap depuisCode(String code) {
        for (PeriodeHeatmap periode : values()) {
            if (periode.code.equals(code)) {
                return periode;
            }
        }
        throw new PeriodeHeatmapInvalideException(CODES_ACCEPTES);
    }

    /** Les codes acceptés, dans l'ordre : {@code 7j, 30j, 90j}. */
    public static String codesAcceptes() {
        return CODES_ACCEPTES;
    }

    /** Début de la fenêtre qui finit à {@code fin} : {@code fin − durée}. Les deux bornes appartiennent à la fenêtre. */
    public LocalDateTime debutPour(LocalDateTime fin) {
        return Objects.requireNonNull(fin, "fin").minus(duree);
    }

    public String code() {
        return code;
    }

    public Duration duree() {
        return duree;
    }
}
