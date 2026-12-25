package com.kartier.domain.model.litige;

/**
 * Ce que les litiges d'une demande imposent à ses fonds séquestrés (#5, #9). Un {@code switch} exhaustif sur cette
 * valeur oblige l'escrow à traiter chaque cas.
 */
public enum EtatFondsLitige {
    /** Aucun litige, ou seulement des litiges retirés : les règles ordinaires de l'escrow s'appliquent. */
    LIBRE,
    /** Un litige est en cours (OPEN, MEDIATION ou ARBITRATION) : ni libération ni remboursement. */
    BLOQUE,
    /** Un litige est tranché (RESOLVED) : les fonds suivent la répartition de la décision, et elle seule. */
    DECISION_A_APPLIQUER
}
