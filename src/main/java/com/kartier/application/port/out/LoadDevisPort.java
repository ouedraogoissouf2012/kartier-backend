package com.kartier.application.port.out;

import com.kartier.domain.model.Devis;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Optional;
import java.util.UUID;

public interface LoadDevisPort {

    Optional<Devis> findById(UUID id);

    /**
     * Le devis actif ({@link com.kartier.domain.model.StatutDevis#estActif()}) de la demande : au plus un, garanti
     * par la base. Le devis {@code ACCEPTE} qu'il renvoie porte le montant à payer (#4).
     */
    Optional<Devis> findActifByDemandeId(UUID demandeId);

    /**
     * Une page des devis de la demande, le plus récent d'abord (date de proposition, puis identifiant décroissant), après
     * le curseur de la pagination (#32, ADR 0013).
     */
    Tranche<Devis> findByDemandeId(UUID demandeId, Pagination pagination);
}
