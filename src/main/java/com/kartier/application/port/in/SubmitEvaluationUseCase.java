package com.kartier.application.port.in;

import com.kartier.domain.model.Evaluation;
import java.util.UUID;

public interface SubmitEvaluationUseCase {

    record Command(
        UUID evaluateurId,
        UUID evalueId,
        UUID demandeId,
        int note,
        String commentaire
    ) {}

    Evaluation execute(Command command);
}
