package com.kartier.bootstrap.planification;

import com.kartier.application.port.in.PurgerPositionsExpireesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Déclenche régulièrement la purge des positions de suivi expirées (#11). Les lectures les ignorent dès leur
 * expiration : l'intervalle ne règle que le temps pendant lequel une position expirée reste en base (au plus
 * l'intervalle, plus la durée d'une purge). Intervalle et délai initial : {@code kartier.suivi.purge.*}
 * ({@code docs/configuration.md}). Une exception est journalisée par Spring et la tâche reprend au tour suivant.
 */
@Component
public class PurgePositionsSuivi {

    private static final Logger LOG = LoggerFactory.getLogger(PurgePositionsSuivi.class);

    private final PurgerPositionsExpireesUseCase purgerPositionsExpirees;

    public PurgePositionsSuivi(PurgerPositionsExpireesUseCase purgerPositionsExpirees) {
        this.purgerPositionsExpirees = purgerPositionsExpirees;
    }

    @Scheduled(initialDelayString = "${kartier.suivi.purge.delai-initial}",
               fixedDelayString = "${kartier.suivi.purge.intervalle}")
    public void purger() {
        int effacees = purgerPositionsExpirees.execute();
        if (effacees > 0) {
            LOG.info("Suivi GPS : {} position(s) expirée(s) effacée(s)", effacees);
        }
    }
}
