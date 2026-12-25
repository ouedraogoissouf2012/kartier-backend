package com.kartier.application.port.in;

import com.kartier.domain.model.Devis;

import java.util.UUID;

/**
 * Le prestataire d'une demande la chiffre (#49). Un devis encore en attente est remplacé ; un devis accepté
 * interdit toute nouvelle proposition. Le client est notifié.
 */
public interface ProposerDevisUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton), jamais une valeur fournie par le client HTTP. */
    record Command(UUID demandeId, UUID userId, long montantXof, String description) {}

    Devis execute(Command command);
}
