package com.kartier.application.port.in;

/**
 * Efface les positions de suivi expirées (#11), selon l'horloge de l'application. Idempotent : plusieurs instances
 * peuvent la lancer en même temps.
 */
public interface PurgerPositionsExpireesUseCase {

    /** @return le nombre de positions effacées */
    int execute();
}
