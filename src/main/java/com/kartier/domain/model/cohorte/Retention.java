package com.kartier.domain.model.cohorte;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Rétention d'un segment de cohorte à un jalon (#17).
 *
 * <ul>
 *   <li>{@link StatutRetention#MESUREE} : le jalon est observable et le segment a des inscrits ; {@code actifs} et
 *       {@code taux} sont publiés ;</li>
 *   <li>{@link StatutRetention#EN_COURS} : le jalon n'est pas encore observable ; ni actifs ni taux, jamais 0 %.
 *       {@code observableLe} dit à partir de quand il le sera ;</li>
 *   <li>{@link StatutRetention#SANS_INSCRIT} : observable, mais personne à mesurer.</li>
 * </ul>
 * Taux : {@code 100 × actifs / inscrits}, en pourcentage, au dixième, la moitié vers le haut (comme le taux de satisfaction
 * de la heatmap et les métriques du Trust Score), calculé en décimal exact.
 *
 * @param jalon        le jalon
 * @param statut       mesurée, en cours ou sans inscrit
 * @param observableLe instant à partir duquel le jalon est observable pour tout le mois ({@link JalonRetention#observableLe})
 * @param actifs       inscrits actifs dans la fenêtre du jalon ; seulement si mesurée
 * @param taux         part des actifs parmi les inscrits, en %, au dixième ; seulement si mesurée
 */
public record Retention(JalonRetention jalon, StatutRetention statut, LocalDateTime observableLe, Long actifs, BigDecimal taux) {

    private static final BigDecimal CENT = BigDecimal.valueOf(100);
    private static final int DECIMALES = 1;

    public Retention {
        Objects.requireNonNull(jalon, "jalon");
        Objects.requireNonNull(statut, "statut");
        Objects.requireNonNull(observableLe, "observableLe");
        boolean mesuree = statut == StatutRetention.MESUREE;
        if (mesuree != (actifs != null) || mesuree != (taux != null)) {
            throw new IllegalArgumentException("Actifs et taux existent si et seulement si la rétention est mesurée : " + statut);
        }
        if (mesuree) {
            if (actifs < 0) {
                throw new IllegalArgumentException("Actifs négatifs : " + actifs);
            }
            if (taux.scale() != DECIMALES || taux.signum() < 0 || taux.compareTo(CENT) > 0) {
                throw new IllegalArgumentException("Taux hors de [0, 100] au dixième : " + taux);
            }
        }
    }

    /**
     * Rétention à {@code jalon} d'un segment de la cohorte {@code mois} qui compte {@code inscrits} personnes, dont
     * {@code actifs} actives dans la fenêtre du jalon, vue à l'instant {@code calculeLe}.
     *
     * @throws IllegalArgumentException si les effectifs sont incohérents (négatifs, plus d'actifs que d'inscrits), même
     *                                  pour un jalon pas encore observable
     */
    public static Retention mesurer(JalonRetention jalon, YearMonth mois, LocalDateTime calculeLe, long inscrits, long actifs) {
        Objects.requireNonNull(jalon, "jalon");
        Objects.requireNonNull(calculeLe, "calculeLe");
        exigerEffectifs(inscrits, actifs);
        LocalDateTime observableLe = jalon.observableLe(mois);
        if (calculeLe.isBefore(observableLe)) {
            return new Retention(jalon, StatutRetention.EN_COURS, observableLe, null, null);
        }
        if (inscrits == 0) {
            return new Retention(jalon, StatutRetention.SANS_INSCRIT, observableLe, null, null);
        }
        return new Retention(jalon, StatutRetention.MESUREE, observableLe, actifs, taux(actifs, inscrits));
    }

    /** {@code 100 × actifs / inscrits}, au dixième, la moitié vers le haut. */
    public static BigDecimal taux(long actifs, long inscrits) {
        exigerEffectifs(inscrits, actifs);
        if (inscrits == 0) {
            throw new IllegalArgumentException("Aucun taux sans inscrit");
        }
        return BigDecimal.valueOf(actifs).multiply(CENT).divide(BigDecimal.valueOf(inscrits), DECIMALES, RoundingMode.HALF_UP);
    }

    private static void exigerEffectifs(long inscrits, long actifs) {
        if (inscrits < 0 || actifs < 0 || actifs > inscrits) {
            throw new IllegalArgumentException("Effectifs incohérents : " + actifs + " actifs sur " + inscrits + " inscrits");
        }
    }
}
