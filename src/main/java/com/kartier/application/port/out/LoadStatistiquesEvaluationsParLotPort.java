package com.kartier.application.port.out;

import com.kartier.domain.model.trustscore.StatistiquesEvaluations;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Cumul des évaluations reçues par plusieurs utilisateurs, lu en une seule requête d'agrégation, quel que soit leur
 * nombre (recherche classée, #13). Même règle que {@link LoadStatistiquesEvaluationsPort} pour un seul.
 */
public interface LoadStatistiquesEvaluationsParLotPort {

    /**
     * Pour chaque évalué demandé, et pour lui seul : nombre d'évaluations reçues et révélées à {@code instant} (#7), et
     * somme de leurs notes. Une entrée par identifiant demandé : 0 et 0 pour qui n'en a aucune.
     */
    Map<UUID, StatistiquesEvaluations> loadReveleesRecuesParLot(Set<UUID> evalueIds, LocalDateTime instant);
}
