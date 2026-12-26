package com.kartier.application.port.out;

import com.kartier.domain.model.statistiques.DemandesParStatut;
import com.kartier.domain.model.statistiques.FenetreStatistiques;

import java.util.List;
import java.util.UUID;

/**
 * Relevé des demandes reçues par un prestataire (#27), en <b>une seule requête d'agrégation</b>, sans charger aucune demande :
 * <ul>
 *   <li>les demandes adressées au prestataire ({@code prestataire_id}) et reçues dans la fenêtre ({@code created_at} dans
 *       [début, fin], bornes incluses ; sans début pour tout l'historique) ;</li>
 *   <li>regroupées par statut actuel ; un statut sans demande n'a pas de ligne ;</li>
 *   <li>avec, par statut, la somme des montants de leur devis au statut {@code ACCEPTE} (au plus un par demande), y compris
 *       pour les demandes annulées : écarter un montant est une règle du domaine ({@code StatistiquesPrestataire}), pas de
 *       la requête.</li>
 * </ul>
 */
public interface LoadDemandesRecuesParStatutPort {

    List<DemandesParStatut> loadPourPrestataire(UUID prestataireId, FenetreStatistiques fenetre);
}
