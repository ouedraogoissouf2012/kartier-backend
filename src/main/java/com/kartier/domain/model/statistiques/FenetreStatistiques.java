package com.kartier.domain.model.statistiques;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Fenêtre de réception des demandes comptées dans les statistiques d'un prestataire (#27) : [{@code debut}, {@code fin}],
 * bornes incluses. {@code fin} est l'instant du calcul ; {@code debut} découle de la période ({@code null} pour tout
 * l'historique : aucune borne basse).
 *
 * @param periode la période demandée
 * @param debut   début de la fenêtre (inclus), {@code fin − durée de la période} ; {@code null} pour {@link PeriodeStatistiques#TOUT}
 * @param fin     instant du calcul, fin de la fenêtre (incluse)
 */
public record FenetreStatistiques(PeriodeStatistiques periode, LocalDateTime debut, LocalDateTime fin) {

    public FenetreStatistiques {
        Objects.requireNonNull(periode, "periode");
        Objects.requireNonNull(fin, "fin");
        LocalDateTime attendu = periode.debutPour(fin).orElse(null);
        if (!Objects.equals(debut, attendu)) {
            throw new IllegalArgumentException("Début " + debut + " incohérent avec la période " + periode.code()
                + " finissant à " + fin + " (attendu : " + attendu + ")");
        }
    }

    /** La fenêtre de {@code periode} qui finit à {@code fin}. */
    public static FenetreStatistiques finissantA(PeriodeStatistiques periode, LocalDateTime fin) {
        Objects.requireNonNull(periode, "periode");
        Objects.requireNonNull(fin, "fin");
        return new FenetreStatistiques(periode, periode.debutPour(fin).orElse(null), fin);
    }
}
