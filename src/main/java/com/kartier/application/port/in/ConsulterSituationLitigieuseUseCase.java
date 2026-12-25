package com.kartier.application.port.in;

import com.kartier.domain.model.litige.SituationLitigieuse;

import java.util.UUID;

/**
 * Ce que les litiges d'une demande imposent à ses fonds (#5, #9), pour un administrateur : fonds libres, bloqués par
 * un litige en cours, ou à répartir selon une décision. Tant que l'escrow n'existe pas, c'est ce qu'un administrateur
 * consulte avant tout règlement manuel ; #5 composera le même calcul ({@link SituationLitigieuse#de}) dans sa propre
 * transaction, pas ce use case.
 */
public interface ConsulterSituationLitigieuseUseCase {

    /** {@code adminId} est l'utilisateur authentifié (jeton). */
    record Query(UUID adminId, UUID demandeId) {}

    SituationLitigieuse execute(Query query);
}
