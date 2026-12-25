package com.kartier.application.service;

import com.kartier.application.port.in.GetDernierePositionUseCase;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LoadPositionSuiviPort;
import com.kartier.domain.exception.AccesSuiviRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.PositionSuivi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Dernière position visible pour le client de la demande (#11). L'expiration est appliquée ici, à la lecture, selon
 * l'horloge de l'application : une position expirée n'est jamais renvoyée, que la purge soit passée ou non.
 */
@Service
@Transactional(readOnly = true)
public class GetDernierePositionService implements GetDernierePositionUseCase {

    private final LoadDemandePort loadDemandePort;
    private final LoadPositionSuiviPort loadPositionSuiviPort;
    private final Clock horloge;

    public GetDernierePositionService(LoadDemandePort loadDemandePort, LoadPositionSuiviPort loadPositionSuiviPort,
                                      Clock horloge) {
        this.loadDemandePort = loadDemandePort;
        this.loadPositionSuiviPort = loadPositionSuiviPort;
        this.horloge = horloge;
    }

    @Override
    public Optional<PositionSuivi> execute(Query query) {
        Demande demande = loadDemandePort.findById(query.demandeId())
            .orElseThrow(AccesSuiviRefuseException::demandeInaccessible);
        PositionSuivi.exigerLeClient(demande, query.userId());

        LocalDateTime maintenant = LocalDateTime.now(horloge);
        return loadPositionSuiviPort.findByDemandeId(demande.getId())
            .filter(position -> position.estVisible(demande, maintenant));
    }
}
