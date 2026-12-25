package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadStatistiquesEvaluationsParLotPort;
import com.kartier.application.port.out.LoadStatistiquesEvaluationsPort;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository.CumulNotes;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository.CumulNotesParEvalue;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Cumul des évaluations reçues et révélées (#7) : une requête d'agrégation, quel que soit le nombre d'évaluations ;
 * une seule aussi pour un lot d'évalués, quel que soit leur nombre (recherche classée, #13).
 */
@Component
@RequiredArgsConstructor
public class StatistiquesEvaluationsPersistenceAdapter implements LoadStatistiquesEvaluationsPort,
    LoadStatistiquesEvaluationsParLotPort {

    private static final StatistiquesEvaluations AUCUNE = new StatistiquesEvaluations(0, 0);

    private final EvaluationJpaRepository evaluationJpaRepository;

    @Override
    public StatistiquesEvaluations loadReveleesRecuesPar(UUID evalueId, LocalDateTime instant) {
        CumulNotes cumul = evaluationJpaRepository.cumulerNotesRecues(evalueId, instant);
        return new StatistiquesEvaluations(cumul.getNombre(), cumul.getSommeNotes());
    }

    @Override
    public Map<UUID, StatistiquesEvaluations> loadReveleesRecuesParLot(Set<UUID> evalueIds, LocalDateTime instant) {
        if (evalueIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, StatistiquesEvaluations> lues = new HashMap<>();
        for (CumulNotesParEvalue ligne : evaluationJpaRepository.cumulerNotesRecuesParLot(evalueIds, instant)) {
            lues.put(ligne.getEvalueId(), new StatistiquesEvaluations(ligne.getNombre(), ligne.getSommeNotes()));
        }
        Map<UUID, StatistiquesEvaluations> parEvalue = new LinkedHashMap<>();
        for (UUID evalueId : evalueIds) {
            parEvalue.put(evalueId, lues.getOrDefault(evalueId, AUCUNE));
        }
        return parEvalue;
    }
}
