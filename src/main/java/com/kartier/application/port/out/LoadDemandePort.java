package com.kartier.application.port.out;

import com.kartier.domain.model.Demande;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Optional;
import java.util.UUID;

public interface LoadDemandePort {
    Optional<Demande> findById(UUID id);

    /**
     * Une page des demandes passées par le client, la plus récente d'abord (date de création, puis identifiant
     * décroissant), après le curseur de la pagination (#32, ADR 0013).
     */
    Tranche<Demande> findByClientId(UUID clientId, Pagination pagination);

    /** Comme {@link #findByClientId}, pour les demandes adressées au prestataire. */
    Tranche<Demande> findByPrestataireId(UUID prestataireId, Pagination pagination);
}
