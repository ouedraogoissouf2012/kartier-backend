package com.kartier.web.dto.response;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.heatmap.CelluleHeatmap;
import com.kartier.domain.model.heatmap.DemandesCategorie;
import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.StatutSatisfaction;
import com.kartier.domain.model.heatmap.TauxSatisfaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Heatmap des demandes par quartier (#15). Des agrégats seulement : aucun identifiant d'utilisateur, aucune coordonnée
 * de demande ; la position d'un quartier est celle de son centre dans le référentiel. Dates : heure locale du serveur,
 * sans fuseau, comme le reste de l'API.
 *
 * @param periode       {@code 7j}, {@code 30j} ou {@code 90j}
 * @param debut         début de la fenêtre glissante (inclus)
 * @param calculeLe     instant du calcul, fin de la fenêtre (incluse)
 * @param valableJusqua instant jusqu'auquel ce calcul est servi par le cache (exclu) ; une heure après le calcul
 * @param regles        règles du taux de satisfaction
 * @param couverture    demandes de la période : sur la carte et hors carte
 * @param quartiers     tous les quartiers du référentiel, du plus demandé au moins demandé, puis par nom
 */
public record HeatmapResponse(
    String periode,
    LocalDateTime debut,
    LocalDateTime calculeLe,
    LocalDateTime valableJusqua,
    Regles regles,
    Couverture couverture,
    List<Quartier> quartiers
) {

    /**
     * @param noteSatisfaisante note minimale d'un client satisfait (4)
     * @param notesMinimales    notes révélées nécessaires pour publier un taux (5)
     */
    public record Regles(int noteSatisfaisante, int notesMinimales) {
        static final Regles ACTUELLES = new Regles(TauxSatisfaction.NOTE_SATISFAISANTE, TauxSatisfaction.NOTES_MINIMALES);
    }

    /**
     * @param demandes        toutes les demandes créées dans la fenêtre, tous statuts
     * @param rattachees      celles rattachées à un quartier (somme des quartiers)
     * @param sansCoordonnees celles sans latitude ou sans longitude
     * @param horsZone        celles hors de toute zone de quartier
     */
    public record Couverture(long demandes, long rattachees, long sansCoordonnees, long horsZone) {
    }

    /**
     * @param quartierId         le quartier
     * @param nom                son nom
     * @param ville              sa ville
     * @param latitude           latitude de son centre
     * @param longitude          longitude de son centre
     * @param rayonKm            rayon de sa zone, en kilomètres
     * @param demandes           demandes de la période rattachées au quartier, tous statuts
     * @param categorieDominante la plus demandée (à égalité : ordre alphabétique) ; {@code null} sans demande
     * @param categories         répartition, de la plus demandée à la moins demandée ; vide sans demande
     * @param satisfaction       taux de satisfaction des clients sur la période
     */
    public record Quartier(UUID quartierId, String nom, String ville, double latitude, double longitude, double rayonKm,
                           long demandes, CategorieService categorieDominante, List<Categorie> categories,
                           Satisfaction satisfaction) {

        static Quartier from(CelluleHeatmap cellule) {
            return new Quartier(
                cellule.quartier().id(),
                cellule.quartier().nom(),
                cellule.quartier().ville(),
                cellule.quartier().centre().latitude(),
                cellule.quartier().centre().longitude(),
                cellule.quartier().rayonKm(),
                cellule.demandes(),
                cellule.categorieDominante(),
                cellule.categories().stream().map(Categorie::from).toList(),
                Satisfaction.from(cellule.satisfaction()));
        }
    }

    /** Demandes d'une catégorie dans le quartier (au moins une). */
    public record Categorie(CategorieService categorie, long demandes) {
        static Categorie from(DemandesCategorie categorie) {
            return new Categorie(categorie.categorie(), categorie.demandes());
        }
    }

    /**
     * @param statut              {@code CALCULE}, ou {@code NON_CALCULE} sous 5 notes révélées
     * @param taux                part des notes de 4 ou 5 étoiles, en %, au dixième ; {@code null} si non calculé
     * @param notes               notes révélées des clients sur la période
     * @param notesSatisfaisantes notes de 4 ou 5 étoiles ; {@code null} si non calculé
     */
    public record Satisfaction(StatutSatisfaction statut, BigDecimal taux, long notes, Long notesSatisfaisantes) {
        static Satisfaction from(TauxSatisfaction taux) {
            return new Satisfaction(taux.statut(), taux.pourcentage(), taux.notes(), taux.notesSatisfaisantes());
        }
    }

    public static HeatmapResponse from(Heatmap heatmap) {
        return new HeatmapResponse(
            heatmap.periode().code(),
            heatmap.debut(),
            heatmap.calculeLe(),
            heatmap.valableJusqua(),
            Regles.ACTUELLES,
            new Couverture(heatmap.demandesTotal(), heatmap.demandesRattachees(),
                heatmap.horsCarte().sansCoordonnees(), heatmap.horsCarte().horsZone()),
            heatmap.quartiers().stream().map(Quartier::from).toList());
    }
}
