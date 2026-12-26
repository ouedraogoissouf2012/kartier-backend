package com.kartier.domain.model.statistiques;

import com.kartier.domain.exception.PeriodeStatistiquesInvalideException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Périodes des statistiques d'un prestataire (#27) : <b>tout</b> son historique, ou une fenêtre glissante de 7, 30 ou
 * 90 jours qui finit à l'instant du calcul (mêmes fenêtres que la heatmap, ADR 0004). Un ensemble fermé, une seule écriture
 * par période ({@code 7j}, pas {@code 7J} ni {@code 7}).
 *
 * <p>Les durées sont des multiples de 24 heures, appliquées à l'heure locale sans fuseau (dates {@code TIMESTAMP} du
 * schéma) : 7j = les 168 heures qui précèdent le calcul. {@code tout} n'a pas de début : seule la fin borne la fenêtre.
 */
public enum PeriodeStatistiques {

    TOUT(PeriodeStatistiques.CODE_PAR_DEFAUT, null),
    SEPT_JOURS("7j", Duration.ofDays(7)),
    TRENTE_JOURS("30j", Duration.ofDays(30)),
    QUATRE_VINGT_DIX_JOURS("90j", Duration.ofDays(90));

    /** Code de la période retenue quand le client n'en donne pas : tout l'historique, sens historique de l'endpoint. */
    public static final String CODE_PAR_DEFAUT = "tout";

    private static final String CODES_ACCEPTES = Arrays.stream(values())
        .map(PeriodeStatistiques::code)
        .collect(Collectors.joining(", "));

    private final String code;
    /** Durée de la fenêtre glissante ; {@code null} pour tout l'historique. */
    private final Duration duree;

    PeriodeStatistiques(String code, Duration duree) {
        this.code = code;
        this.duree = duree;
    }

    /**
     * La période écrite {@code code}, à l'identique.
     *
     * @throws PeriodeStatistiquesInvalideException pour toute autre écriture, absente ou vide comprise
     */
    public static PeriodeStatistiques depuisCode(String code) {
        for (PeriodeStatistiques periode : values()) {
            if (periode.code.equals(code)) {
                return periode;
            }
        }
        throw new PeriodeStatistiquesInvalideException(CODES_ACCEPTES);
    }

    /** Les codes acceptés, dans l'ordre : {@code tout, 7j, 30j, 90j}. */
    public static String codesAcceptes() {
        return CODES_ACCEPTES;
    }

    /**
     * Début de la fenêtre qui finit à {@code fin} : {@code fin − durée}, inclus ; vide pour tout l'historique.
     */
    public Optional<LocalDateTime> debutPour(LocalDateTime fin) {
        Objects.requireNonNull(fin, "fin");
        return duree == null ? Optional.empty() : Optional.of(fin.minus(duree));
    }

    public String code() {
        return code;
    }
}
