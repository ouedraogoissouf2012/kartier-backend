package com.kartier.application.port.in;

import com.kartier.domain.exception.PrestataireIntrouvableException;
import com.kartier.domain.model.trustscore.TrustScore;

import java.util.UUID;

/**
 * Trust Score d'un prestataire (#6), calculé à la lecture sur ses données courantes : il tient compte de
 * toute nouvelle évaluation, demande clôturée ou vérification dès l'appel suivant.
 */
public interface ComputeTrustScoreUseCase {

    /** @throws PrestataireIntrouvableException si aucun compte prestataire ne porte cet identifiant */
    TrustScore execute(UUID prestataireId);
}
