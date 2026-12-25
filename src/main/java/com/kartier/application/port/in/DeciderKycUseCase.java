package com.kartier.application.port.in;

import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;

import java.util.UUID;

/**
 * Un administrateur valide ou refuse la pièce d'identité en attente d'un prestataire (#8) ; un refus exige un
 * motif. Le prestataire est notifié de la décision.
 */
public interface DeciderKycUseCase {

    /** {@code adminId} est l'utilisateur authentifié (jeton) ; {@code motif} n'accompagne qu'un refus. */
    record Command(UUID adminId, UUID prestataireId, StatutKyc decision, String motif) {}

    DossierKyc execute(Command command);
}
