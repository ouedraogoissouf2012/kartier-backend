package com.kartier.web.dto.response;

import com.kartier.domain.model.litige.EtatFondsLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.SituationLitigieuse;
import com.kartier.domain.model.litige.StatutLitige;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Ce que les litiges d'une demande imposent à ses fonds (#5, #9) : {@code LIBRE}, {@code BLOQUE} (litige en cours) ou
 * {@code DECISION_A_APPLIQUER} (litige tranché, {@code decision} renseignée). {@code finDuDelaiDeSignalement} : fin
 * (exclue) du délai d'ouverture d'un litige sur une demande terminée ; {@code null} sinon.
 */
public record SituationLitigieuseResponse(
    UUID demandeId,
    EtatFondsLitige etat,
    boolean fondsBloques,
    UUID litigeId,
    StatutLitige statutLitige,
    DecisionLitigeResponse decision,
    LocalDateTime finDuDelaiDeSignalement
) {
    public static SituationLitigieuseResponse from(SituationLitigieuse s) {
        Litige litige = s.litige().orElse(null);
        return new SituationLitigieuseResponse(
            s.demandeId(),
            s.etat(),
            s.fondsBloques(),
            litige == null ? null : litige.getId(),
            litige == null ? null : litige.getStatut(),
            s.decision().map(d -> DecisionLitigeResponse.from(d, litige.etapeDeLaDecision().orElseThrow())).orElse(null),
            s.finDuDelaiDeSignalement().orElse(null));
    }
}
