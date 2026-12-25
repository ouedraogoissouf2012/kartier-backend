package com.kartier.application.port.in;

import com.kartier.domain.model.kyc.DocumentKyc;

import java.util.UUID;

/** Un administrateur lit la pièce d'identité d'un prestataire (#8). Chaque lecture est journalisée. */
public interface ConsulterDocumentKycUseCase {

    /** {@code adminId} est l'utilisateur authentifié (jeton). */
    record Query(UUID adminId, UUID prestataireId) {}

    DocumentKyc execute(Query query);
}
