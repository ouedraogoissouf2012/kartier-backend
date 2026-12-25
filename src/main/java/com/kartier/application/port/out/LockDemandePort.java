package com.kartier.application.port.out;

import com.kartier.domain.model.Demande;

import java.util.Optional;
import java.util.UUID;

/**
 * Charge une demande en la verrouillant jusqu'à la fin de la transaction en cours. Deux opérations concurrentes
 * qui verrouillent la même demande s'exécutent l'une après l'autre : la seconde voit ce que la première a écrit
 * (deux notes simultanées d'une revue en double aveugle, #7).
 */
public interface LockDemandePort {

    Optional<Demande> chargerEtVerrouiller(UUID demandeId);
}
