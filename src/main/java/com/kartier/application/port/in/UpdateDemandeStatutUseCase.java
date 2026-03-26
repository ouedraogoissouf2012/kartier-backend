package com.kartier.application.port.in;

import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;

import java.util.UUID;

public interface UpdateDemandeStatutUseCase {

    record Command(UUID demandeId, UUID userId, StatutDemande nouveauStatut) {}

    Demande execute(Command command);
}
