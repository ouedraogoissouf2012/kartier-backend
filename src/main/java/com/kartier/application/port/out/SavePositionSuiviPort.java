package com.kartier.application.port.out;

import com.kartier.domain.model.PositionSuivi;

/** Écriture des positions de suivi, à appeler dans la transaction du use case. */
public interface SavePositionSuiviPort {

    /**
     * Enregistre la position comme la seule de sa demande : elle remplace la précédente, de façon atomique même si
     * deux écritures arrivent en même temps.
     */
    void enregistrer(PositionSuivi position);
}
