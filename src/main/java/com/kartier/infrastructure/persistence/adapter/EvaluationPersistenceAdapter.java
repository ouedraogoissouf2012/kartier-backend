package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadEvaluationsDemandePort;
import com.kartier.application.port.out.SaveEvaluationPort;
import com.kartier.domain.exception.ConflitEvaluationException;
import com.kartier.domain.model.Evaluation;
import com.kartier.infrastructure.persistence.mapper.EvaluationPersistenceMapper;
import com.kartier.infrastructure.persistence.repository.EvaluationJpaRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Évaluations d'une revue en double aveugle (#7) : lecture par demande, insertion, révélation. */
@Component
@RequiredArgsConstructor
public class EvaluationPersistenceAdapter implements LoadEvaluationsDemandePort, SaveEvaluationPort {

    /** Une note par participant et par demande (V14). */
    static final String CONTRAINTE_UNE_NOTE_PAR_PARTICIPANT = "uk_evaluations_demande_evaluateur";

    private final EvaluationJpaRepository evaluationRepository;

    @Override
    public List<Evaluation> findByDemandeId(UUID demandeId) {
        return evaluationRepository.findByDemandeId(demandeId).stream()
            .map(entite -> EvaluationPersistenceMapper.versDomaine(entite, null))
            .toList();
    }

    /**
     * Insertion envoyée aussitôt ({@code saveAndFlush}) : une violation de l'unicité (demande, évaluateur) survient
     * ici, où elle devient « déjà soumise » (409), et non au commit, où elle deviendrait une erreur 500. Le verrou
     * posé sur la demande rend ce cas exceptionnel ; la contrainte reste la garantie de dernier recours.
     */
    @Override
    public Evaluation enregistrer(Evaluation evaluation) {
        try {
            return EvaluationPersistenceMapper.versDomaine(
                evaluationRepository.saveAndFlush(EvaluationPersistenceMapper.versEntite(evaluation)), null);
        } catch (DataIntegrityViolationException violation) {
            if (violeLaContrainte(violation, CONTRAINTE_UNE_NOTE_PAR_PARTICIPANT)) {
                throw new ConflitEvaluationException(ConflitEvaluationException.Motif.DEJA_SOUMISE);
            }
            throw violation;
        }
    }

    @Override
    public void reveler(UUID evaluationId, LocalDateTime instant) {
        if (evaluationRepository.reveler(evaluationId, instant) != 1) {
            throw new IllegalStateException("Aucune évaluation " + evaluationId + " à révéler");
        }
    }

    private static boolean violeLaContrainte(Throwable erreur, String contrainte) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                && contrainte.equalsIgnoreCase(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
