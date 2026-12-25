package com.kartier.application.port.out;

import com.kartier.domain.model.Evaluation;

import java.util.List;
import java.util.UUID;

/** Évaluations rattachées à une demande, révélées ou non : la revue décide de ce que chacun peut en voir (#7). */
public interface LoadEvaluationsDemandePort {

    List<Evaluation> findByDemandeId(UUID demandeId);
}
