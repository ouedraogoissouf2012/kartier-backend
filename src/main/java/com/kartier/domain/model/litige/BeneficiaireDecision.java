package com.kartier.domain.model.litige;

/** En faveur de qui un litige est tranché (#9). */
public enum BeneficiaireDecision {
    /** Le client obtient gain de cause : aucune part pour le prestataire. */
    CLIENT,
    /** Le prestataire obtient gain de cause : tout lui revient. */
    PRESTATAIRE,
    /** Torts partagés : le prestataire reçoit une part comprise entre 1 et 99 %. */
    PARTAGE
}
