package com.kartier.domain.model.cohorte;

import com.kartier.domain.model.UserRole;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Rétention des cohortes d'une plage de mois (#17), calculée à un instant.
 *
 * <ul>
 *   <li><b>Cohorte</b> : les clients et prestataires inscrits pendant un mois civil ({@code users.created_at}, heure
 *       locale sans fuseau du schéma). Les administrateurs n'en font jamais partie. Les comptes désactivés en font
 *       partie : sinon la désactivation d'un compte changerait après coup une cohorte passée.</li>
 *   <li><b>Toutes les cohortes de la plage</b>, une par mois, du plus ancien au plus récent, même sans inscrit : l'axe d'un
 *       graphique de cohortes est continu.</li>
 *   <li><b>Jalons</b> : J30, J60, J90 ({@link JalonRetention}), mesurés seulement une fois observables pour tout le mois
 *       ({@link StatutRetention#EN_COURS} sinon).</li>
 * </ul>
 *
 * @param plage         les mois demandés
 * @param calculeLe     instant du calcul (horloge injectée, heure locale, à la microseconde)
 * @param valableJusqua instant jusqu'auquel ce calcul est servi par le cache (exclu)
 * @param cohortes      une cohorte par mois de la plage, dans l'ordre
 */
public record RetentionCohortes(PlageCohortes plage, LocalDateTime calculeLe, LocalDateTime valableJusqua,
                                List<Cohorte> cohortes) {

    public RetentionCohortes {
        Objects.requireNonNull(plage, "plage");
        Objects.requireNonNull(calculeLe, "calculeLe");
        Objects.requireNonNull(valableJusqua, "valableJusqua");
        cohortes = List.copyOf(Objects.requireNonNull(cohortes, "cohortes"));
        if (!valableJusqua.isAfter(calculeLe)) {
            throw new IllegalArgumentException("Validité " + valableJusqua + " qui ne suit pas le calcul " + calculeLe);
        }
        if (plage.jusqua().isAfter(YearMonth.from(calculeLe))) {
            throw new IllegalArgumentException("Plage jusqu'à " + plage.jusqua() + " après le mois du calcul " + calculeLe);
        }
        if (!cohortes.stream().map(Cohorte::mois).toList().equals(plage.mois())) {
            throw new IllegalArgumentException("Une cohorte par mois de la plage, dans l'ordre, est attendue");
        }
        for (Cohorte cohorte : cohortes) {
            for (SegmentCohorte segment : List.of(cohorte.ensemble(), cohorte.clients(), cohorte.prestataires())) {
                for (Retention mesure : segment.retention()) {
                    if ((mesure.statut() == StatutRetention.EN_COURS) != calculeLe.isBefore(mesure.observableLe())) {
                        throw new IllegalArgumentException("Cohorte " + cohorte.mois() + " vue à un autre instant que " + calculeLe);
                    }
                }
            }
        }
    }

    /**
     * Rétention des cohortes de {@code plage} vue à l'instant {@code calculeLe}, à partir des effectifs relevés : un mois
     * ou un rôle sans effectifs n'a pas d'inscrit.
     *
     * @throws IllegalArgumentException si un effectif est hors de la plage ou relevé deux fois (même mois, même rôle)
     */
    public static RetentionCohortes calculer(PlageCohortes plage, LocalDateTime calculeLe, LocalDateTime valableJusqua,
                                             List<EffectifsCohorte> effectifs) {
        Objects.requireNonNull(plage, "plage");
        Objects.requireNonNull(calculeLe, "calculeLe");
        Objects.requireNonNull(effectifs, "effectifs");
        List<YearMonth> moisDeLaPlage = plage.mois();
        Map<Cle, EffectifsCohorte> parCle = new HashMap<>();
        for (EffectifsCohorte effectif : effectifs) {
            if (!moisDeLaPlage.contains(effectif.mois())) {
                throw new IllegalArgumentException("Effectifs de " + effectif.mois() + " hors de la plage " + plage);
            }
            if (parCle.put(new Cle(effectif.mois(), effectif.role()), effectif) != null) {
                throw new IllegalArgumentException("Effectifs relevés deux fois : " + effectif.mois() + " " + effectif.role());
            }
        }
        List<Cohorte> cohortes = new ArrayList<>();
        for (YearMonth mois : moisDeLaPlage) {
            cohortes.add(Cohorte.mesurer(calculeLe,
                parCle.getOrDefault(new Cle(mois, UserRole.CLIENT), EffectifsCohorte.aucun(mois, UserRole.CLIENT)),
                parCle.getOrDefault(new Cle(mois, UserRole.PRESTATAIRE), EffectifsCohorte.aucun(mois, UserRole.PRESTATAIRE))));
        }
        return new RetentionCohortes(plage, calculeLe, valableJusqua, cohortes);
    }

    private record Cle(YearMonth mois, UserRole role) {
    }
}
