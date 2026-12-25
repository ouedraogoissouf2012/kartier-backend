package com.kartier.application.port.in;

import com.kartier.domain.model.sequestre.Sequestre;

import java.util.UUID;

/**
 * Encaissement d'un séquestre confirmé par le prestataire de paiement (#5) : PENDING → HELD, ou remboursement immédiat
 * si la demande a été annulée entre-temps. Appelé par l'adapter du prestataire de paiement (#4) quand il a vérifié la
 * notification de paiement, jamais par un client : aucun endpoint ne l'expose. Idempotent : la même confirmation
 * rejouée ne change rien.
 */
public interface EnregistrerEncaissementUseCase {

    /**
     * @param referenceEncaissement référence du paiement chez le prestataire de paiement
     * @param montantRecuXof        montant effectivement reçu, contrôlé contre le devis accepté
     */
    record Command(UUID sequestreId, String referenceEncaissement, long montantRecuXof) {}

    Sequestre execute(Command command);
}
