package com.kartier.application.port.in;

import com.kartier.domain.model.certification.SituationCertification;

import java.util.UUID;

/**
 * Le prestataire connecté consulte son badge (#38) : l'état de son dossier et, critère par critère, ce qui lui
 * manque encore pour pouvoir le demander.
 */
public interface GetCertificationUseCase {

    SituationCertification execute(UUID prestataireId);
}
