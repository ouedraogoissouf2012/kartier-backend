package com.kartier.domain.model.heatmap;

import com.kartier.domain.model.CategorieService;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Activité relevée d'un quartier sur une fenêtre (#15), telle que la rend {@code LoadActiviteQuartiersPort} : ses
 * demandes par catégorie (seules les catégories demandées y figurent) et la répartition des notes révélées de ses
 * clients. Les règles de la heatmap s'appliquent ensuite ({@link CelluleHeatmap}).
 */
public record ActiviteQuartier(QuartierCarte quartier, Map<CategorieService, Long> demandesParCategorie, RepartitionNotes notes) {

    public ActiviteQuartier {
        Objects.requireNonNull(quartier, "quartier");
        Objects.requireNonNull(demandesParCategorie, "demandesParCategorie");
        Objects.requireNonNull(notes, "notes");
        EnumMap<CategorieService, Long> copie = new EnumMap<>(CategorieService.class);
        demandesParCategorie.forEach((categorie, demandes) -> {
            Objects.requireNonNull(categorie, "categorie");
            if (demandes == null || demandes < 1) {
                throw new IllegalArgumentException("Une catégorie relevée a au moins une demande : " + categorie + " " + demandes);
            }
            copie.put(categorie, demandes);
        });
        demandesParCategorie = Collections.unmodifiableMap(copie);
    }
}
