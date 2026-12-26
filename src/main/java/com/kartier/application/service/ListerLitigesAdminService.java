package com.kartier.application.service;

import com.kartier.application.port.in.ListerLitigesAdminUseCase;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** File d'examen des litiges (#9), réservée aux administrateurs actifs (vérifiés en base, #29). */
@Service
@Transactional(readOnly = true)
public class ListerLitigesAdminService implements ListerLitigesAdminUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadLitigePort loadLitigePort;

    public ListerLitigesAdminService(LoadUserPort loadUserPort, LoadLitigePort loadLitigePort) {
        this.loadUserPort = loadUserPort;
        this.loadLitigePort = loadLitigePort;
    }

    @Override
    public Tranche<Litige> execute(Query query) {
        loadUserPort.findById(query.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesLitigeRefuseException::reserveAuxAdministrateurs);
        return loadLitigePort.findByStatutIn(query.statuts(), query.pagination());
    }
}
