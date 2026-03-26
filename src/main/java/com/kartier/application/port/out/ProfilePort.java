package com.kartier.application.port.out;

import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ServiceOffert;

import java.util.List;
import java.util.UUID;

public interface ProfilePort {
    List<ServiceOffert> findServicesByPrestataire(UUID prestataireId);
    List<Evaluation> findEvaluationsByEvalue(UUID evalueId);
    Evaluation saveEvaluation(Evaluation evaluation);
    Double findNoteMoyenne(UUID evalueId);
    long countEvaluations(UUID evalueId);
    String findQuartierNom(UUID quartierId);
}
