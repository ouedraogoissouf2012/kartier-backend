package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.EvaluationEntity;

/**
 * Une évaluation et le nom de son évaluateur, lus par la même instruction SQL (#31 :
 * {@link EvaluationJpaRepository#findReveleesRecues}).
 */
public record EvaluationAvecEvaluateur(EvaluationEntity evaluation, String evaluateurNom) {
}
