package com.kartier.application.port.out;

import com.kartier.domain.model.cohorte.EffectifsCohorte;
import com.kartier.domain.model.cohorte.JalonRetention;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Effectifs des cohortes (#17), relevés en <b>une seule requête d'agrégation</b>, quel que soit le nombre d'inscrits et
 * d'interactions :
 * <ul>
 *   <li><b>inscrits</b> : les utilisateurs {@code CLIENT} et {@code PRESTATAIRE} dont l'inscription
 *       ({@code users.created_at}) est dans [{@code debut}, {@code fin}[, comptes désactivés compris, regroupés par mois
 *       civil d'inscription et par rôle ; un mois et un rôle sans inscrit ne sont pas rendus ;</li>
 *   <li><b>actifs</b> : pour chaque {@link JalonRetention}, ceux d'entre eux qui ont au moins une interaction (vue
 *       {@code activites_utilisateurs}, V24) dans [inscription + début de fenêtre, inscription + fin de fenêtre[, quelle
 *       que soit l'heure du calcul (la publication d'un jalon pas encore observable est refusée par le domaine).</li>
 * </ul>
 * Aucun identifiant d'utilisateur ne sort de la base : des comptes seulement.
 */
public interface LoadEffectifsCohortesPort {

    List<EffectifsCohorte> loadInscritsEntre(LocalDateTime debut, LocalDateTime fin);
}
