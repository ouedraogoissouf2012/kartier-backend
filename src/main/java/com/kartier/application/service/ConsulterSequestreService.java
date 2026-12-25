package com.kartier.application.service;

import com.kartier.application.port.in.ConsulterSequestreUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.LoadSequestrePort;
import com.kartier.domain.exception.AccesSequestreRefuseException;
import com.kartier.domain.exception.SequestreIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.litige.SituationLitigieuse;
import com.kartier.domain.model.sequestre.EtatSequestre;
import com.kartier.domain.model.sequestre.Sequestre;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Séquestre d'une demande pour son client ou son prestataire (#5) : une simple lecture, sans verrou. Un tiers reçoit le
 * même refus qu'une demande inexistante, avant toute lecture du séquestre.
 */
@Service
@Transactional(readOnly = true)
public class ConsulterSequestreService implements ConsulterSequestreUseCase {

    private final LoadDemandePort loadDemandePort;
    private final LoadSequestrePort loadSequestrePort;
    private final LoadLitigePort loadLitigePort;

    public ConsulterSequestreService(LoadDemandePort loadDemandePort, LoadSequestrePort loadSequestrePort,
                                     LoadLitigePort loadLitigePort) {
        this.loadDemandePort = loadDemandePort;
        this.loadSequestrePort = loadSequestrePort;
        this.loadLitigePort = loadLitigePort;
    }

    @Override
    public EtatSequestre execute(Query query) {
        Demande demande = loadDemandePort.findById(query.demandeId())
            .orElseThrow(AccesSequestreRefuseException::demandeInaccessible);
        Sequestre.exigerParticipant(demande, query.userId());
        Sequestre sequestre = loadSequestrePort.findByDemandeId(demande.getId())
            .orElseThrow(SequestreIntrouvableException::new);
        return EtatSequestre.de(sequestre, demande, SituationLitigieuse.de(demande, loadLitigePort.findByDemandeId(demande.getId())));
    }
}
