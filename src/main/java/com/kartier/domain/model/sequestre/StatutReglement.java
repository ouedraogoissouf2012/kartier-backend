package com.kartier.domain.model.sequestre;

/**
 * Exécution du règlement d'un séquestre réglé (#5) par le prestataire de paiement (#4). Un séquestre réglé dit à qui
 * reviennent les fonds ; ce statut dit seulement si l'ordre a été <b>transmis</b>, jamais que l'argent est arrivé :
 * la confirmation de l'exécution reviendra à #4. Liste à garder alignée sur {@code ck_transactions_reglement} (V23).
 */
public enum StatutReglement {
    /** L'ordre de règlement attend d'être transmis (aucun prestataire de paiement configuré, ou indisponible). */
    A_TRANSMETTRE,
    /** Le prestataire de paiement a accepté l'ordre, sous sa référence. */
    TRANSMIS
}
