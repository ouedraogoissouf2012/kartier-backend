package com.kartier.application.port.out;

import com.kartier.domain.model.heatmap.ActiviteQuartiers;

import java.time.LocalDateTime;

/**
 * Activité de tous les quartiers du référentiel sur [{@code debut}, {@code fin}] (bornes incluses), relevée en <b>une
 * seule requête d'agrégation</b>, quel que soit le nombre de quartiers, de demandes et de notes (#15) :
 * <ul>
 *   <li><b>demandes</b> : de tous statuts, créées dans la fenêtre, comptées par catégorie, rattachées au quartier par
 *       la règle du surge pricing (#14, ADR 0003 : parmi les zones qui contiennent la demande, le centre le plus proche,
 *       à égalité le plus petit identifiant), la même fonction SQL pour les deux ;</li>
 *   <li><b>hors carte</b> : les demandes de la fenêtre sans latitude ou sans longitude, et celles hors de toute zone ;</li>
 *   <li><b>notes</b> : la répartition des notes données par le client au prestataire, révélées dans la fenêtre
 *       ({@code revealed_at} dans [début, fin] : une note révélée après la fin ne l'est pas encore à cet instant), sur
 *       les demandes rattachées au quartier, quelle que soit leur date de création ;</li>
 *   <li>chaque quartier une fois, même sans demande ni note.</li>
 * </ul>
 * Aucun identifiant d'utilisateur ni aucune coordonnée de demande ne sort de la base : des comptes seulement.
 */
public interface LoadActiviteQuartiersPort {

    ActiviteQuartiers loadEntre(LocalDateTime debut, LocalDateTime fin);
}
