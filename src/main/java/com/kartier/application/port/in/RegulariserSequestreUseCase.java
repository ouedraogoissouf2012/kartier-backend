package com.kartier.application.port.in;

import com.kartier.domain.model.sequestre.Sequestre;

import java.util.Optional;
import java.util.UUID;

/**
 * Régularisation d'un séquestre par la tâche planifiée (#5) : libération automatique, remboursement, décision d'un
 * litige, annulation. Idempotente et sûre en concurrence : plusieurs instances peuvent la lancer en même temps sur le
 * même séquestre, un seul mouvement a lieu.
 */
public interface RegulariserSequestreUseCase {

    /** @return le séquestre après régularisation ; vide s'il n'y avait rien à faire */
    Optional<Sequestre> execute(UUID sequestreId);
}
