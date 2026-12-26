package com.kartier.domain.model.cohorte;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Jalons de rétention d'une cohorte (#17). <b>Actif à J+N</b> : au moins une interaction (vue
 * {@code activites_utilisateurs}, V24) dans les {@value #FENETRE_JOURS} jours qui précèdent J+N, soit
 * [inscription + N − 30 jours, inscription + N jours[, en jours de 24 heures, à l'heure locale sans fuseau des dates du
 * schéma. Les trois fenêtres sont contiguës et disjointes : [J, J+30[, [J+30, J+60[, [J+60, J+90[.
 *
 * <p><b>Observable</b> : un jalon se mesure pour une cohorte (un mois d'inscription) quand la fenêtre de son dernier
 * inscrit possible est close, c'est-à-dire à partir du 1er du mois suivant à minuit + N jours. Avant, une partie des
 * inscrits n'a pas encore eu ses 30 jours : publier un taux le sous-estimerait.
 */
public enum JalonRetention {

    J30(30),
    J60(60),
    J90(90);

    /** Durée de la fenêtre d'activité d'un jalon, en jours : « actif = au moins une interaction en 30 jours » (#17). */
    public static final int FENETRE_JOURS = 30;

    private final int jours;

    JalonRetention(int jours) {
        this.jours = jours;
    }

    /** N, en jours après l'inscription. */
    public int jours() {
        return jours;
    }

    /** Début de la fenêtre d'activité, en jours après l'inscription (inclus) : N − 30. */
    public int debutFenetreJours() {
        return jours - FENETRE_JOURS;
    }

    /** Fin de la fenêtre d'activité, en jours après l'inscription (exclue) : N. */
    public int finFenetreJours() {
        return jours;
    }

    /** Instant à partir duquel ce jalon est mesurable pour tous les inscrits de {@code mois} : le 1er du mois suivant + N jours. */
    public LocalDateTime observableLe(YearMonth mois) {
        return Objects.requireNonNull(mois, "mois").plusMonths(1).atDay(1).atStartOfDay().plusDays(jours);
    }
}
