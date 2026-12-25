package com.kartier.domain.model.surge;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

/**
 * Offre et demande d'un quartier pour le surge pricing (#14), mesurées sur une fenêtre glissante de {@link #FENETRE}
 * qui finit à l'instant de lecture. Les règles de comptage (contrat de {@code LoadTensionQuartierPort}) :
 * <ul>
 *   <li><b>demandes ouvertes</b> : statut OUVERTE (aucun prestataire ne s'y est encore engagé), créées dans la fenêtre,
 *       bornes incluses, avec latitude et longitude, et rattachées au quartier : parmi les quartiers dont la zone
 *       (cercle de centre {@code latitude, longitude} et de rayon {@code rayon_km}, bord inclus) contient la demande,
 *       celui dont le centre est le plus proche, à égalité le plus petit identifiant. Une demande appartient ainsi à un
 *       quartier au plus ; hors de toute zone, ou sans coordonnées, elle ne compte nulle part ;</li>
 *   <li><b>prestataires disponibles</b> : comptes PRESTATAIRE actifs, dont le quartier déclaré est celui-ci, avec au
 *       moins un service disponible, comptés une fois chacun : ceux que la recherche montre aux clients.</li>
 * </ul>
 *
 * @param quartierId              le quartier
 * @param nom                     son nom
 * @param ville                   sa ville
 * @param demandesOuvertes        demandes ouvertes rattachées au quartier sur la fenêtre
 * @param prestatairesDisponibles prestataires disponibles du quartier, à l'instant de lecture
 */
public record TensionQuartier(UUID quartierId, String nom, String ville, long demandesOuvertes, long prestatairesDisponibles) {

    /**
     * Fenêtre des demandes : 24 heures. Une demande de service de proximité attend une réponse dans la journée ; une
     * demande restée ouverte plus longtemps (rien ne l'expire) est le plus souvent abandonnée, et ne doit pas majorer
     * indéfiniment son quartier. Plus courte, la fenêtre ne verrait presque aucune demande aux volumes d'un quartier.
     */
    public static final Duration FENETRE = Duration.ofHours(24);

    public TensionQuartier {
        Objects.requireNonNull(quartierId, "quartierId");
        Objects.requireNonNull(nom, "nom");
        Objects.requireNonNull(ville, "ville");
        if (demandesOuvertes < 0 || prestatairesDisponibles < 0) {
            throw new IllegalArgumentException(
                "Compte négatif : " + demandesOuvertes + " demandes, " + prestatairesDisponibles + " prestataires");
        }
    }
}
