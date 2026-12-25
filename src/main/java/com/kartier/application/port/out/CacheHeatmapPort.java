package com.kartier.application.port.out;

import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;

import java.time.Instant;
import java.util.Objects;
import java.util.function.Function;

/**
 * Cache des heatmaps (#15), une entrée par période. Port plutôt que classe du use case : l'implémentation en mémoire
 * (une instance) pourra être remplacée par un cache partagé entre instances sans toucher au use case.
 */
public interface CacheHeatmapPort {

    /**
     * Période de validité d'un calcul : de l'instant où il est fait (inclus) à celui où il cesse d'être servi (exclu).
     */
    record Validite(Instant calculeLe, Instant valableJusqua) {
        public Validite {
            Objects.requireNonNull(calculeLe, "calculeLe");
            Objects.requireNonNull(valableJusqua, "valableJusqua");
            if (!valableJusqua.isAfter(calculeLe)) {
                throw new IllegalArgumentException("Validité vide : " + calculeLe + " → " + valableJusqua);
            }
        }

        /** {@code true} si {@code instant} est dans [calculeLe, valableJusqua[. */
        public boolean contient(Instant instant) {
            return !instant.isBefore(calculeLe) && instant.isBefore(valableJusqua);
        }
    }

    /**
     * La heatmap de la période en cache si l'instant présent est dans sa validité ; sinon le résultat de {@code calcul},
     * appelé avec la validité qu'aura le résultat (son instant de calcul et sa fin), mis en cache puis renvoyé.
     * Au plus un calcul à la fois par période : les appels concurrents l'attendent et reçoivent son résultat. Un calcul
     * en erreur n'est jamais mis en cache, et une heatmap expirée n'est jamais resservie.
     */
    Heatmap obtenir(PeriodeHeatmap periode, Function<Validite, Heatmap> calcul);
}
