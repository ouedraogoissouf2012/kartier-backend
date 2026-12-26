package com.kartier.web.dto.response;

import com.kartier.domain.model.statistiques.StatistiquesPrestataire;

import java.time.LocalDateTime;

/**
 * Statistiques du prestataire connecté ({@code GET /api/v1/users/me/stats}, #27, ADR 0008). Tous les chiffres portent sur les
 * demandes adressées au prestataire et reçues pendant la fenêtre, chacune dans son statut au moment du calcul ; définitions
 * détaillées : {@link StatistiquesPrestataire}. Dates : heure locale du serveur, sans fuseau, comme le reste de l'API.
 *
 * <p>Changement de contrat (#27) : {@code demandesRefusees} n'existe plus (un refus ne se distingue pas d'un retrait du
 * client avant #56 : voir {@code demandesAnnulees}) ; {@code demandesAcceptees} compte les demandes en cours <b>et</b>
 * terminées ; {@code tauxAcceptation} est {@code null} sans demande ayant reçu une issue.
 *
 * @param periode                 {@code tout}, {@code 7j}, {@code 30j} ou {@code 90j}
 * @param debut                   début de la fenêtre (inclus) ; {@code null} pour {@code tout}
 * @param fin                     instant du calcul, fin de la fenêtre (incluse)
 * @param totalDemandes           demandes reçues dans la fenêtre, tous statuts ; somme des quatre compteurs par statut
 * @param demandesEnAttente       statut OUVERTE : sans réponse du prestataire
 * @param demandesAcceptees       acceptées par le prestataire : en cours + terminées
 * @param demandesEnCours         statut EN_COURS
 * @param demandesTerminees       statut TERMINEE
 * @param demandesAnnulees        statut ANNULEE : refusées par le prestataire ou retirées par le client avant acceptation
 * @param tauxAcceptation         {@code 100 × acceptées / (acceptées + annulées)}, entier arrondi vers le bas ; {@code null}
 *                                si ce dénominateur est nul
 * @param montantDevisAcceptesXof somme des devis acceptés de ces demandes, sauf annulées, en francs CFA ; pas un revenu
 */
public record PrestataireStatsResponse(
    String periode,
    LocalDateTime debut,
    LocalDateTime fin,
    long totalDemandes,
    long demandesEnAttente,
    long demandesAcceptees,
    long demandesEnCours,
    long demandesTerminees,
    long demandesAnnulees,
    Integer tauxAcceptation,
    long montantDevisAcceptesXof
) {

    public static PrestataireStatsResponse from(StatistiquesPrestataire stats) {
        var taux = stats.tauxAcceptation();
        return new PrestataireStatsResponse(
            stats.fenetre().periode().code(),
            stats.fenetre().debut(),
            stats.fenetre().fin(),
            stats.totalDemandes(),
            stats.demandesEnAttente(),
            stats.demandesAcceptees(),
            stats.demandesEnCours(),
            stats.demandesTerminees(),
            stats.demandesAnnulees(),
            taux.isPresent() ? Integer.valueOf(taux.getAsInt()) : null,
            stats.montantDevisAcceptesXof());
    }
}
