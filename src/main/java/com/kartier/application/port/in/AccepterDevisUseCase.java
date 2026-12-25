package com.kartier.application.port.in;

import com.kartier.domain.model.Devis;

import java.util.UUID;

/**
 * Le client de la demande accepte un devis en attente et non expiré (#49). Le montant accepté est figé : c'est la
 * seule source du montant à payer (#4). Le prestataire est notifié.
 */
public interface AccepterDevisUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton). */
    record Command(UUID devisId, UUID userId) {}

    Devis execute(Command command);
}
