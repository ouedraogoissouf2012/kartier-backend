package com.kartier.application.port.out;

import com.kartier.domain.exception.RefusMetierException;

import java.util.UUID;

/**
 * Fermeture des sessions temps réel (STOMP) ouvertes par un utilisateur dont les jetons viennent d'être révoqués (#29) : un
 * abonnement déjà accepté recevrait sinon les messages et les positions diffusés après la désactivation.
 *
 * <p>La fermeture a lieu après la validation de la transaction du use case appelant, et jamais si elle est annulée : une
 * reconnexion immédiate relit alors l'état validé et est refusée.
 */
public interface FermerSessionsTempsReelPort {

    /**
     * @param motif le refus que reçoivent désormais les jetons de l'utilisateur, transmis au client avant la fermeture
     */
    void fermerSessions(UUID utilisateurId, RefusMetierException motif);
}
