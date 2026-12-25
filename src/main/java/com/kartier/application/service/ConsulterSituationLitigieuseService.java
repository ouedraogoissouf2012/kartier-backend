package com.kartier.application.service;

import com.kartier.application.port.in.ConsulterSituationLitigieuseUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.DemandeIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.User;
import com.kartier.domain.model.litige.SituationLitigieuse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Situation des fonds d'une demande au regard de ses litiges (#5, #9), pour un administrateur actif. Le calcul est
 * celui du domaine ({@link SituationLitigieuse#de}) ; une simple lecture, sans verrou : l'escrow, qui déplace des
 * fonds, devra verrouiller la demande avant de faire le même calcul.
 */
@Service
@Transactional(readOnly = true)
public class ConsulterSituationLitigieuseService implements ConsulterSituationLitigieuseUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadDemandePort loadDemandePort;
    private final LoadLitigePort loadLitigePort;

    public ConsulterSituationLitigieuseService(LoadUserPort loadUserPort, LoadDemandePort loadDemandePort,
                                               LoadLitigePort loadLitigePort) {
        this.loadUserPort = loadUserPort;
        this.loadDemandePort = loadDemandePort;
        this.loadLitigePort = loadLitigePort;
    }

    @Override
    public SituationLitigieuse execute(Query query) {
        loadUserPort.findById(query.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesLitigeRefuseException::reserveAuxAdministrateurs);
        Demande demande = loadDemandePort.findById(query.demandeId())
            .orElseThrow(() -> new DemandeIntrouvableException(query.demandeId()));
        return SituationLitigieuse.de(demande, loadLitigePort.findByDemandeId(demande.getId()));
    }
}
