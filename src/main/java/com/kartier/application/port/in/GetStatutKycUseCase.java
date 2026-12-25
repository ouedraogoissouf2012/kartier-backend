package com.kartier.application.port.in;

import com.kartier.domain.model.kyc.DossierKyc;

import java.util.UUID;

/** Le prestataire connecté lit son statut KYC (#8) : NOT_SUBMITTED s'il n'a rien soumis. */
public interface GetStatutKycUseCase {

    /** {@code prestataireId} est l'utilisateur authentifié (jeton). */
    DossierKyc execute(UUID prestataireId);
}
