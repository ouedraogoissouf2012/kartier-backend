package com.kartier.domain.model.heatmap;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Heatmap des demandes par quartier (#15), calculée à un instant pour une période.
 *
 * <ul>
 *   <li><b>Fenêtre</b> : [{@code debut}, {@code calculeLe}], bornes incluses, glissante, de la durée de la période ;</li>
 *   <li><b>Quartiers</b> : tous ceux du référentiel, même sans activité, du plus demandé au moins demandé, puis par
 *       nom, puis par identifiant (ordre des UUID de PostgreSQL) : un ordre déterministe ;</li>
 *   <li><b>Hors carte</b> : les demandes de la période qu'aucun quartier ne reçoit ;</li>
 *   <li><b>Validité</b> : {@code valableJusqua} (exclu), instant jusqu'auquel ce calcul est servi par le cache.</li>
 * </ul>
 */
public record Heatmap(PeriodeHeatmap periode, LocalDateTime debut, LocalDateTime calculeLe, LocalDateTime valableJusqua,
                      List<CelluleHeatmap> quartiers, DemandesHorsCarte horsCarte) {

    /** Du plus demandé au moins demandé ; à égalité, par nom, puis par identifiant (texte de l'UUID, ordre de PostgreSQL). */
    public static final Comparator<CelluleHeatmap> ORDRE_DES_QUARTIERS = Comparator
        .comparingLong(CelluleHeatmap::demandes).reversed()
        .thenComparing(cellule -> cellule.quartier().nom())
        .thenComparing(cellule -> cellule.quartier().id().toString());

    public Heatmap {
        Objects.requireNonNull(periode, "periode");
        Objects.requireNonNull(debut, "debut");
        Objects.requireNonNull(calculeLe, "calculeLe");
        Objects.requireNonNull(valableJusqua, "valableJusqua");
        quartiers = List.copyOf(Objects.requireNonNull(quartiers, "quartiers"));
        Objects.requireNonNull(horsCarte, "horsCarte");
        if (!debut.equals(periode.debutPour(calculeLe))) {
            throw new IllegalArgumentException("Début " + debut + " incohérent avec la période " + periode.code()
                + " qui finit à " + calculeLe);
        }
        if (!valableJusqua.isAfter(calculeLe)) {
            throw new IllegalArgumentException("Validité " + valableJusqua + " qui ne suit pas le calcul " + calculeLe);
        }
        Set<UUID> vus = new HashSet<>();
        for (int i = 0; i < quartiers.size(); i++) {
            CelluleHeatmap cellule = quartiers.get(i);
            if (!vus.add(cellule.quartier().id())) {
                throw new IllegalArgumentException("Quartier présent deux fois : " + cellule.quartier().id());
            }
            if (i > 0 && ORDRE_DES_QUARTIERS.compare(quartiers.get(i - 1), cellule) > 0) {
                throw new IllegalArgumentException("Quartiers hors de l'ordre publié");
            }
        }
    }

    /**
     * Heatmap de la période qui finit à {@code calculeLe}, à partir de l'activité relevée sur [début, calculeLe].
     *
     * @param valableJusqua fin de validité du calcul (exclue), donnée par le cache
     */
    public static Heatmap calculer(PeriodeHeatmap periode, LocalDateTime calculeLe, LocalDateTime valableJusqua,
                                   ActiviteQuartiers activite) {
        Objects.requireNonNull(periode, "periode");
        Objects.requireNonNull(activite, "activite");
        List<CelluleHeatmap> cellules = activite.quartiers().stream()
            .map(CelluleHeatmap::de)
            .sorted(ORDRE_DES_QUARTIERS)
            .toList();
        return new Heatmap(periode, periode.debutPour(calculeLe), calculeLe, valableJusqua, cellules, activite.horsCarte());
    }

    /** Demandes de la période rattachées à un quartier. */
    public long demandesRattachees() {
        return quartiers.stream().mapToLong(CelluleHeatmap::demandes).reduce(0, Math::addExact);
    }

    /** Toutes les demandes de la période : rattachées, sans coordonnées et hors zone. */
    public long demandesTotal() {
        return Math.addExact(demandesRattachees(), horsCarte.total());
    }
}
