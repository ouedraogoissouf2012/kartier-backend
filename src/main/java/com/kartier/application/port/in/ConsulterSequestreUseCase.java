package com.kartier.application.port.in;

import com.kartier.domain.model.sequestre.EtatSequestre;

import java.util.UUID;

/** Séquestre d'une demande (#5), pour son client ou son prestataire. */
public interface ConsulterSequestreUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton). */
    record Query(UUID demandeId, UUID userId) {}

    EtatSequestre execute(Query query);
}
