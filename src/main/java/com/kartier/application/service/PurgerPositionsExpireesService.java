package com.kartier.application.service;

import com.kartier.application.port.in.PurgerPositionsExpireesUseCase;
import com.kartier.application.port.out.EffacerPositionSuiviPort;
import com.kartier.domain.model.PositionSuivi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Purge des positions de suivi expirées (#11). Les lectures les ignorent déjà dès l'expiration : la purge les efface
 * de la base. La limite vient de l'horloge injectée, ce qui rend la purge déterministe en test.
 */
@Service
@Transactional
public class PurgerPositionsExpireesService implements PurgerPositionsExpireesUseCase {

    private final EffacerPositionSuiviPort effacerPositionSuiviPort;
    private final Clock horloge;

    public PurgerPositionsExpireesService(EffacerPositionSuiviPort effacerPositionSuiviPort, Clock horloge) {
        this.effacerPositionSuiviPort = effacerPositionSuiviPort;
        this.horloge = horloge;
    }

    @Override
    public int execute() {
        return effacerPositionSuiviPort.effacerRecuesJusquA(PositionSuivi.limiteDeConservation(LocalDateTime.now(horloge)));
    }
}
