package com.kartier.application.service;

import com.kartier.application.port.in.ConsulterLitigeUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.LitigeIntrouvableException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.litige.Litige;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Lecture d'un litige (#9) par un participant de sa demande, ou par un administrateur actif. Un participant est
 * reconnu sur la demande, sans lecture de son compte ; un tiers reçoit le refus d'un litige inexistant.
 */
@Service
@Transactional(readOnly = true)
public class ConsulterLitigeService implements ConsulterLitigeUseCase {

    private final LoadLitigePort loadLitigePort;
    private final LoadDemandePort loadDemandePort;
    private final LoadUserPort loadUserPort;

    public ConsulterLitigeService(LoadLitigePort loadLitigePort, LoadDemandePort loadDemandePort, LoadUserPort loadUserPort) {
        this.loadLitigePort = loadLitigePort;
        this.loadDemandePort = loadDemandePort;
        this.loadUserPort = loadUserPort;
    }

    @Override
    public Litige execute(Query query) {
        Optional<Litige> litige = loadLitigePort.findById(query.litigeId());
        boolean participant = litige
            .flatMap(trouve -> loadDemandePort.findById(trouve.getDemandeId())
                .flatMap(demande -> trouve.acteurDe(demande, query.userId())))
            .isPresent();
        if (participant) {
            return litige.get();
        }
        boolean administrateur = loadUserPort.findById(query.userId()).filter(User::isAdmin).filter(User::isActif).isPresent();
        if (!administrateur) {
            throw AccesLitigeRefuseException.litigeInaccessible();
        }
        return litige.orElseThrow(LitigeIntrouvableException::new);
    }
}
