package com.kartier.domain.model.statistiques;

import com.kartier.domain.model.StatutDemande;

import java.util.Objects;

/**
 * Ligne du relevé des demandes reçues par un prestataire (#27) : ses demandes d'un statut (statut actuel), et la somme des
 * montants de leur devis accepté. Une demande a au plus un devis accepté (index {@code ux_devis_actif_par_demande}, #49).
 *
 * @param statut                  statut actuel des demandes
 * @param demandes                nombre de demandes dans ce statut
 * @param montantDevisAcceptesXof somme des montants de leur devis au statut {@code ACCEPTE}, en francs CFA ; 0 sans devis accepté
 */
public record DemandesParStatut(StatutDemande statut, long demandes, long montantDevisAcceptesXof) {

    public DemandesParStatut {
        Objects.requireNonNull(statut, "statut");
        if (demandes < 0 || montantDevisAcceptesXof < 0) {
            throw new IllegalArgumentException("Relevé négatif pour " + statut + " : " + demandes + " demandes, "
                + montantDevisAcceptesXof + " XOF");
        }
    }
}
