package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.DemandeEntity;

/**
 * Une demande et les noms de ses deux participants, lus par la même instruction SQL (#31 :
 * {@link DemandeJpaRepository#AVEC_NOMS}). {@code prestataireNom} est {@code null} pour une demande adressée à personne.
 */
public record DemandeAvecNoms(DemandeEntity demande, String clientNom, String prestataireNom) {
}
