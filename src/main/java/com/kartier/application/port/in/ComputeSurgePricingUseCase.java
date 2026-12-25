package com.kartier.application.port.in;

import com.kartier.domain.exception.QuartierIntrouvableException;
import com.kartier.domain.model.surge.SurgePricing;

import java.util.UUID;

/**
 * Surge pricing d'un quartier (#14) : majoration indicative déduite du ratio demandes ouvertes / prestataires
 * disponibles, calculée à la lecture sur les 24 dernières heures. Rien n'est stocké, aucun devis ni paiement n'est
 * modifié.
 */
public interface ComputeSurgePricingUseCase {

    /** @throws QuartierIntrouvableException si aucun quartier ne porte cet identifiant */
    SurgePricing execute(UUID quartierId);
}
