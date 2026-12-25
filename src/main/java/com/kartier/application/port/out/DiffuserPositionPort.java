package com.kartier.application.port.out;

import com.kartier.domain.model.PositionSuivi;

/**
 * Diffusion en temps réel d'une position aux abonnés autorisés du suivi de sa demande (#11). La diffusion a lieu
 * après la validation de la transaction du use case appelant, et jamais si elle est annulée : on ne diffuse pas une
 * position qui ne serait pas enregistrée.
 */
public interface DiffuserPositionPort {

    void diffuser(PositionSuivi position);
}
