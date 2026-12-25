package com.kartier.web.dto.response;

import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Un dossier KYC tel que l'administration le voit (#8). La pièce elle-même se lit par
 * {@code GET /api/v1/admin/users/{prestataireId}/kyc-document} : la clé de stockage n'est jamais exposée.
 */
public record DossierKycResponse(
    UUID prestataireId,
    StatutKyc statut,
    TypeDocumentKyc typeDocument,
    LocalDateTime soumisLe,
    LocalDateTime decideLe,
    UUID decidePar,
    String motifRefus
) {
    public static DossierKycResponse from(DossierKyc d) {
        return new DossierKycResponse(d.getPrestataireId(), d.getStatut(), d.getTypeDocument(), d.getSoumisLe(),
            d.getDecideLe(), d.getDecidePar(), d.getMotifRefus());
    }
}
