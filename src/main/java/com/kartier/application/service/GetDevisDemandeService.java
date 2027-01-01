package com.kartier.application.service;

import com.kartier.application.port.in.GetDevisDemandeUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadDevisPort;
import com.kartier.domain.exception.AccesDevisRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Historique des devis d'une demande (#49), pour ses deux participants seulement. Une demande inexistante et une
 * demande étrangère donnent le même refus.
 */
@Service
@Transactional(readOnly = true)
public class GetDevisDemandeService implements GetDevisDemandeUseCase {

    private final LoadDemandePort loadDemandePort;
    private final LoadDevisPort loadDevisPort;

    public GetDevisDemandeService(LoadDemandePort loadDemandePort, LoadDevisPort loadDevisPort) {
        this.loadDemandePort = loadDemandePort;
        this.loadDevisPort = loadDevisPort;
    }

    @Override
    public Tranche<Devis> execute(Query query) {
        Demande demande = loadDemandePort.findById(query.demandeId())
            .filter(d -> d.participant(query.userId()).isPresent())
            .orElseThrow(AccesDevisRefuseException::demandeInaccessible);
        return loadDevisPort.findByDemandeId(demande.getId(), query.pagination());
    }
}
