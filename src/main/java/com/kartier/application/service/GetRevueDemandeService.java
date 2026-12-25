package com.kartier.application.service;

import com.kartier.application.port.in.GetRevueDemandeUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadEvaluationsDemandePort;
import com.kartier.domain.exception.DemandeIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.RevueDemande;
import com.kartier.domain.model.VueRevue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Revue d'une demande vue par l'un de ses participants (#7). Ce que chacun peut voir est décidé par le domaine
 * ({@link RevueDemande#vuePour}), à l'instant donné par l'horloge : une note se révèle à l'échéance sans qu'aucune
 * tâche planifiée n'écrive quoi que ce soit.
 */
@Service
@Transactional(readOnly = true)
public class GetRevueDemandeService implements GetRevueDemandeUseCase {

    private final LoadDemandePort loadDemandePort;
    private final LoadEvaluationsDemandePort loadEvaluationsDemandePort;
    private final Clock horloge;

    public GetRevueDemandeService(LoadDemandePort loadDemandePort,
                                  LoadEvaluationsDemandePort loadEvaluationsDemandePort,
                                  Clock horloge) {
        this.loadDemandePort = loadDemandePort;
        this.loadEvaluationsDemandePort = loadEvaluationsDemandePort;
        this.horloge = horloge;
    }

    @Override
    public VueRevue execute(Query query) {
        Demande demande = loadDemandePort.findById(query.demandeId())
            .orElseThrow(() -> new DemandeIntrouvableException(query.demandeId()));
        return new RevueDemande(demande, loadEvaluationsDemandePort.findByDemandeId(demande.getId()))
            .vuePour(query.lecteurId(), LocalDateTime.now(horloge));
    }
}
