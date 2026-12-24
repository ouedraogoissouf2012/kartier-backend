package com.kartier.application.port.out;

import com.kartier.domain.model.Devis;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoadDevisPort {

    Optional<Devis> findById(UUID id);

    /**
     * Le devis actif ({@link com.kartier.domain.model.StatutDevis#estActif()}) de la demande : au plus un, garanti
     * par la base. Le devis {@code ACCEPTE} qu'il renvoie porte le montant à payer (#4).
     */
    Optional<Devis> findActifByDemandeId(UUID demandeId);

    /** Tous les devis de la demande, le plus récent d'abord. */
    List<Devis> findByDemandeId(UUID demandeId);
}
