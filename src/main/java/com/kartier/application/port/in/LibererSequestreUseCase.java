package com.kartier.application.port.in;

import com.kartier.domain.model.sequestre.EtatSequestre;

import java.util.UUID;

/**
 * Le client confirme la prestation terminée et libère les fonds séquestrés au prestataire (#5), sans attendre la fin
 * du délai de signalement.
 */
public interface LibererSequestreUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton). */
    record Command(UUID demandeId, UUID userId) {}

    EtatSequestre execute(Command command);
}
