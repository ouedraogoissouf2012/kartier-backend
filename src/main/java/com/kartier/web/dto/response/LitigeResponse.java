package com.kartier.web.dto.response;

import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.litige.ActeurLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.MotifLitige;
import com.kartier.domain.model.litige.StatutLitige;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Un litige tel que l'API le présente (#9).
 *
 * <ul>
 *   <li>{@code fondsBloques} : vrai tant que le litige est en cours (OPEN, MEDIATION, ARBITRATION) ;</li>
 *   <li>{@code etapeSuivante} : palier atteint par {@code PUT /disputes/{id}/escalate}, {@code null} s'il n'y en a plus ;</li>
 *   <li>{@code escaladeAuteurPossibleLe}, {@code escaladeDefendeurPossibleLe} : instant à partir duquel l'auteur, ou la
 *       partie mise en cause, peut escalader ; {@code null} s'il ne le peut pas ;</li>
 *   <li>{@code decision} : {@code null} tant que le litige n'est pas tranché.</li>
 * </ul>
 */
public record LitigeResponse(
    UUID id,
    UUID demandeId,
    UUID auteurId,
    ParticipantDemande roleAuteur,
    MotifLitige motif,
    String description,
    StatutLitige statut,
    boolean fondsBloques,
    LocalDateTime ouvertLe,
    LocalDateTime mediationLe,
    ActeurLitige mediationDemandeePar,
    LocalDateTime arbitrageLe,
    ActeurLitige arbitrageDemandePar,
    LocalDateTime closLe,
    StatutLitige etapeSuivante,
    LocalDateTime escaladeAuteurPossibleLe,
    LocalDateTime escaladeDefendeurPossibleLe,
    DecisionLitigeResponse decision
) {
    public static LitigeResponse from(Litige l) {
        return new LitigeResponse(
            l.getId(),
            l.getDemandeId(),
            l.getAuteurId(),
            l.getRoleAuteur(),
            l.getMotif(),
            l.getDescription(),
            l.getStatut(),
            l.getStatut().estEnCours(),
            l.getOuvertLe(),
            l.getMediationLe(),
            l.getMediationDemandeePar(),
            l.getArbitrageLe(),
            l.getArbitrageDemandePar(),
            l.getClosLe(),
            l.getStatut().etapeSuivante().orElse(null),
            l.escaladePossibleLe(ActeurLitige.AUTEUR).orElse(null),
            l.escaladePossibleLe(ActeurLitige.DEFENDEUR).orElse(null),
            l.getDecision().map(d -> DecisionLitigeResponse.from(d, l.etapeDeLaDecision().orElseThrow())).orElse(null));
    }
}
