package com.kartier.application.port.out;

import com.kartier.domain.model.PositionSuivi;

import java.util.Optional;
import java.util.UUID;

public interface LoadPositionSuiviPort {

    /** La position stockée pour la demande (au plus une), expirée ou non : la visibilité relève du domaine. */
    Optional<PositionSuivi> findByDemandeId(UUID demandeId);
}
