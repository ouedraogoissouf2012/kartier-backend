package com.kartier.domain.model.heatmap;

import com.kartier.domain.model.CategorieService;

import java.util.Objects;

/** Nombre de demandes d'une catégorie dans un quartier, sur la période (au moins une). */
public record DemandesCategorie(CategorieService categorie, long demandes) {

    public DemandesCategorie {
        Objects.requireNonNull(categorie, "categorie");
        if (demandes < 1) {
            throw new IllegalArgumentException("Une catégorie relevée a au moins une demande : " + categorie + " " + demandes);
        }
    }
}
