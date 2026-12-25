package com.kartier.domain.model.heatmap;

import com.kartier.domain.vo.GeoLocation;

import java.util.Objects;
import java.util.UUID;

/**
 * Un quartier du référentiel tel que la carte le dessine : sa zone est le cercle de centre {@code centre} et de rayon
 * {@code rayonKm} (règle de rattachement de #14). Données de référence publiques, aucune donnée personnelle.
 */
public record QuartierCarte(UUID id, String nom, String ville, GeoLocation centre, double rayonKm) {

    public QuartierCarte {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(nom, "nom");
        Objects.requireNonNull(ville, "ville");
        Objects.requireNonNull(centre, "centre");
        // !(x >= 0) plutôt que x < 0 : NaN échoue à toute comparaison et doit être refusé.
        if (!(rayonKm >= 0) || Double.isInfinite(rayonKm)) {
            throw new IllegalArgumentException("Rayon de quartier invalide : un nombre fini, positif ou nul, est attendu");
        }
    }
}
