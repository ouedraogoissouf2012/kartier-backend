package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadStatistiquesEvaluationsPort;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository.CumulNotes;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Cumul des évaluations reçues et révélées (#7) : une requête d'agrégation, quel que soit le nombre d'évaluations.
 */
@Component
@RequiredArgsConstructor
public class StatistiquesEvaluationsPersistenceAdapter implements LoadStatistiquesEvaluationsPort {

    private final EvaluationJpaRepository evaluationJpaRepository;

    @Override
    public StatistiquesEvaluations loadReveleesRecuesPar(UUID evalueId, LocalDateTime instant) {
        CumulNotes cumul = evaluationJpaRepository.cumulerNotesRecues(evalueId, instant);
        return new StatistiquesEvaluations(cumul.getNombre(), cumul.getSommeNotes());
    }
}
