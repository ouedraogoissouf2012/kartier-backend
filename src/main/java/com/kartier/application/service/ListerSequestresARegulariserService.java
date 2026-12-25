package com.kartier.application.service;

import com.kartier.application.port.in.ListerSequestresARegulariserUseCase;
import com.kartier.application.port.out.LoadSequestrePort;
import com.kartier.domain.model.sequestre.Sequestre;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Présélection des séquestres que la tâche planifiée doit faire changer (#5), selon l'horloge de l'application. Chaque
 * séquestre est ensuite régularisé dans sa propre transaction ({@code RegulariserSequestreService}), qui reste seul juge.
 */
@Service
@Transactional(readOnly = true)
public class ListerSequestresARegulariserService implements ListerSequestresARegulariserUseCase {

    /** Séquestres traités par passage, au plus : le reste l'est au passage suivant, le plus ancien d'abord. */
    static final int TAILLE_DU_LOT = 200;

    private final LoadSequestrePort loadSequestrePort;
    private final Clock horloge;

    public ListerSequestresARegulariserService(LoadSequestrePort loadSequestrePort, Clock horloge) {
        this.loadSequestrePort = loadSequestrePort;
        this.horloge = horloge;
    }

    @Override
    public List<UUID> execute() {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        return loadSequestrePort.findIdsARegulariser(Sequestre.clotureAuPlusTardPourLiberation(maintenant), TAILLE_DU_LOT);
    }
}
