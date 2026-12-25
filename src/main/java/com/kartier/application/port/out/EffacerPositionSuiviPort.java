package com.kartier.application.port.out;

import java.time.LocalDateTime;
import java.util.UUID;

/** Effacement des positions de suivi (#11), à appeler dans la transaction du use case. */
public interface EffacerPositionSuiviPort {

    /** Efface la position de la demande, s'il y en a une (fin de l'intervention). */
    void effacer(UUID demandeId);

    /**
     * Efface toutes les positions reçues à {@code limite} ou avant (purge des positions expirées).
     *
     * @return le nombre de positions effacées
     */
    int effacerRecuesJusquA(LocalDateTime limite);
}
