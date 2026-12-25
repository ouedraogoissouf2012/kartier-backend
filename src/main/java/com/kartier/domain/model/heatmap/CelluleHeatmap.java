package com.kartier.domain.model.heatmap;

import com.kartier.domain.model.CategorieService;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Un quartier sur la heatmap des demandes (#15) : agrégats seulement, aucune identité ni coordonnée de demande.
 *
 * <ul>
 *   <li><b>demandes</b> : toutes les demandes de la période rattachées au quartier, tous statuts ;</li>
 *   <li><b>categories</b> : leur répartition, de la plus demandée à la moins demandée, à égalité dans l'ordre
 *       alphabétique du code de la catégorie ({@link #ORDRE_DES_CATEGORIES}) ;</li>
 *   <li><b>categorieDominante</b> : la première de la répartition ; {@code null} pour un quartier sans demande.
 *       L'ordre alphabétique est un départage arbitraire mais <em>stable</em> (il ne dépend ni de l'ordre de lecture de
 *       la base ni de l'ordre de déclaration de l'énumération, qui peut changer) et reproductible par un client à
 *       partir de la répartition, qui montre aussi les ex æquo ;</li>
 *   <li><b>satisfaction</b> : {@link TauxSatisfaction}.</li>
 * </ul>
 */
public record CelluleHeatmap(QuartierCarte quartier, long demandes, List<DemandesCategorie> categories,
                             CategorieService categorieDominante, TauxSatisfaction satisfaction) {

    /** De la plus demandée à la moins demandée ; à égalité, ordre alphabétique du code. */
    public static final Comparator<DemandesCategorie> ORDRE_DES_CATEGORIES = Comparator
        .comparingLong(DemandesCategorie::demandes).reversed()
        .thenComparing(categorie -> categorie.categorie().name());

    public CelluleHeatmap {
        Objects.requireNonNull(quartier, "quartier");
        categories = List.copyOf(Objects.requireNonNull(categories, "categories"));
        Objects.requireNonNull(satisfaction, "satisfaction");
        long somme = 0;
        Set<CategorieService> vues = new HashSet<>();
        for (int i = 0; i < categories.size(); i++) {
            DemandesCategorie categorie = categories.get(i);
            if (!vues.add(categorie.categorie())) {
                throw new IllegalArgumentException("Catégorie en double : " + categorie.categorie());
            }
            if (i > 0 && ORDRE_DES_CATEGORIES.compare(categories.get(i - 1), categorie) > 0) {
                throw new IllegalArgumentException("Répartition hors de l'ordre publié : " + categories);
            }
            somme = Math.addExact(somme, categorie.demandes());
        }
        if (demandes != somme) {
            throw new IllegalArgumentException("Demandes " + demandes + " différentes de la somme des catégories " + somme);
        }
        CategorieService premiere = categories.isEmpty() ? null : categories.get(0).categorie();
        if (!Objects.equals(categorieDominante, premiere)) {
            throw new IllegalArgumentException("Catégorie dominante " + categorieDominante + " au lieu de " + premiere);
        }
    }

    /** Cellule d'un quartier à partir de son activité relevée. */
    public static CelluleHeatmap de(ActiviteQuartier activite) {
        Objects.requireNonNull(activite, "activite");
        List<DemandesCategorie> categories = activite.demandesParCategorie().entrySet().stream()
            .map(entree -> new DemandesCategorie(entree.getKey(), entree.getValue()))
            .sorted(ORDRE_DES_CATEGORIES)
            .toList();
        long demandes = categories.stream().mapToLong(DemandesCategorie::demandes).reduce(0, Math::addExact);
        CategorieService dominante = categories.isEmpty() ? null : categories.get(0).categorie();
        return new CelluleHeatmap(activite.quartier(), demandes, categories, dominante,
            TauxSatisfaction.mesurer(activite.notes()));
    }
}
