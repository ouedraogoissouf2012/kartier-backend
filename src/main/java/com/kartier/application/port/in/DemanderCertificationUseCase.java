package com.kartier.application.port.in;

import com.kartier.domain.model.certification.Certification;

import java.util.UUID;

/**
 * Le prestataire connecté dépose une demande de badge (#38). Elle n'est recevable que s'il remplit tous les critères
 * et, après un refus, une fois le délai écoulé.
 */
public interface DemanderCertificationUseCase {

    Certification execute(UUID prestataireId);
}
