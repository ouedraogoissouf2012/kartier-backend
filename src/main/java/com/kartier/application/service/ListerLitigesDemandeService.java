package com.kartier.application.service;

import com.kartier.application.port.in.ListerLitigesDemandeUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.exception.AccesLitigeRefuseException;
import com.kartier.domain.exception.DemandeIntrouvableException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.User;
import com.kartier.domain.model.litige.Litige;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Litiges d'une demande (#9), retirés compris, le plus récent d'abord : pour ses deux participants (c'est ainsi que la
 * partie mise en cause retrouve le litige ouvert contre elle) et pour les administrateurs actifs.
 */
@Service
@Transactional(readOnly = true)
public class ListerLitigesDemandeService implements ListerLitigesDemandeUseCase {

    private final LoadDemandePort loadDemandePort;
    private final LoadLitigePort loadLitigePort;
    private final LoadUserPort loadUserPort;

    public ListerLitigesDemandeService(LoadDemandePort loadDemandePort, LoadLitigePort loadLitigePort, LoadUserPort loadUserPort) {
        this.loadDemandePort = loadDemandePort;
        this.loadLitigePort = loadLitigePort;
        this.loadUserPort = loadUserPort;
    }

    @Override
    public List<Litige> execute(Query query) {
        Optional<Demande> demande = loadDemandePort.findById(query.demandeId());
        boolean participant = demande.flatMap(trouvee -> trouvee.participant(query.userId())).isPresent();
        if (!participant) {
            boolean administrateur = loadUserPort.findById(query.userId()).filter(User::isAdmin).filter(User::isActif).isPresent();
            if (!administrateur) {
                throw AccesLitigeRefuseException.demandeInaccessible();
            }
            demande.orElseThrow(() -> new DemandeIntrouvableException(query.demandeId()));
        }
        return loadLitigePort.findByDemandeId(query.demandeId());
    }
}
