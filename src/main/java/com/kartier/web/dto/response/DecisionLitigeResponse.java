package com.kartier.web.dto.response;

import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.DecisionLitige;
import com.kartier.domain.model.litige.StatutLitige;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Décision sur un litige (#9). {@code partPrestatairePourcent} : 0 en faveur du client, 100 en faveur du prestataire,
 * de 1 à 99 pour un partage ; {@code etape} : MEDIATION (accord des parties constaté) ou ARBITRATION.
 */
public record DecisionLitigeResponse(
    BeneficiaireDecision enFaveurDe,
    int partPrestatairePourcent,
    String motivation,
    UUID decideePar,
    LocalDateTime decideeLe,
    StatutLitige etape
) {
    public static DecisionLitigeResponse from(DecisionLitige decision, StatutLitige etape) {
        return new DecisionLitigeResponse(decision.enFaveurDe(), decision.partPrestatairePourcent(), decision.motivation(),
            decision.decideePar(), decision.decideeLe(), etape);
    }
}
