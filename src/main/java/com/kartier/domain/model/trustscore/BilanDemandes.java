package com.kartier.domain.model.trustscore;

/**
 * Demandes clôturées d'un prestataire : celles qu'il a menées à terme et celles qui ont été annulées.
 * Les demandes ouvertes ou en cours n'y figurent pas : leur issue n'est pas connue.
 *
 * @param terminees demandes au statut TERMINEE
 * @param annulees  demandes au statut ANNULEE (refusées par le prestataire ou annulées par le client avant acceptation)
 */
public record BilanDemandes(long terminees, long annulees) {

    public BilanDemandes {
        if (terminees < 0 || annulees < 0) {
            throw new IllegalArgumentException("Compteur de demandes négatif : terminées " + terminees + ", annulées " + annulees);
        }
    }
}
