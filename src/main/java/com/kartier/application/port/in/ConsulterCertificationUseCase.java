package com.kartier.application.port.in;

import com.kartier.domain.model.certification.DossierCertification;

import java.util.UUID;

/**
 * Un administrateur consulte le dossier de badge d'un prestataire (#38) : son état courant et l'historique complet
 * des actions, de la plus ancienne à la plus récente.
 */
public interface ConsulterCertificationUseCase {

    /** {@code adminId} est l'utilisateur authentifié (jeton) ; {@code prestataireId} vient du chemin. */
    record Query(UUID adminId, UUID prestataireId) {}

    DossierCertification execute(Query query);
}
