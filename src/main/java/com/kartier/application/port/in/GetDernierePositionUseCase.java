package com.kartier.application.port.in;

import com.kartier.domain.model.PositionSuivi;

import java.util.Optional;
import java.util.UUID;

/**
 * Dernière position du prestataire encore visible pour le client de la demande (#11) : pour afficher la carte dès
 * l'ouverture de l'écran de suivi, sans attendre la prochaine publication. Vide si aucune position n'a été publiée,
 * si elle a expiré, ou si l'intervention n'est pas en cours.
 */
public interface GetDernierePositionUseCase {

    /** {@code userId} est l'utilisateur authentifié (jeton). */
    record Query(UUID demandeId, UUID userId) {}

    Optional<PositionSuivi> execute(Query query);
}
