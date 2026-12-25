package com.kartier.domain.model.sequestre;

/**
 * Pourquoi un séquestre a été clos (#5). Liste à garder alignée sur la contrainte {@code ck_transactions_motif} (V23).
 */
public enum MotifCloture {
    /** Le client a confirmé la prestation terminée : libération sans attendre le délai de signalement. */
    CONFIRMATION_CLIENT,
    /** Prestation terminée, délai de signalement écoulé sans litige : libération automatique. */
    LIBERATION_AUTOMATIQUE,
    /** Un litige a été tranché : sa décision fixe la répartition (#9). */
    DECISION_LITIGE,
    /** La demande a été annulée : séquestre annulé si rien n'a été payé, remboursement intégral sinon. */
    DEMANDE_ANNULEE
}
