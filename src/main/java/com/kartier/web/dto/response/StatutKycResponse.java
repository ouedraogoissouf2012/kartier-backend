package com.kartier.web.dto.response;

import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;

import java.time.LocalDateTime;

/**
 * Le dossier KYC tel que son prestataire le voit (#8) : statut, format de la pièce, dates, motif d'un refus. Ni la
 * clé de stockage ni l'administrateur qui a décidé n'y figurent.
 */
public record StatutKycResponse(
    StatutKyc statut,
    TypeDocumentKyc typeDocument,
    LocalDateTime soumisLe,
    LocalDateTime decideLe,
    String motifRefus
) {
    public static StatutKycResponse from(DossierKyc d) {
        return new StatutKycResponse(d.getStatut(), d.getTypeDocument(), d.getSoumisLe(), d.getDecideLe(), d.getMotifRefus());
    }
}
