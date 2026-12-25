package com.kartier.application.port.in;

import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.Litige;

import java.util.UUID;

/**
 * Un administrateur tranche un litige en médiation (accord des parties) ou en arbitrage (#9) : décision motivée, en
 * faveur du client, du prestataire, ou partagée. Les deux parties sont notifiées. La décision est la donnée d'entrée
 * de l'escrow (#5) et du Trust Score.
 */
public interface ResoudreLitigeUseCase {

    /**
     * {@code adminId} est l'utilisateur authentifié (jeton), dont le rôle est vérifié à nouveau en base ;
     * {@code partPrestatairePourcent} n'accompagne qu'un partage.
     */
    record Command(UUID litigeId, UUID adminId, BeneficiaireDecision enFaveurDe, Integer partPrestatairePourcent,
                   String motivation) {}

    Litige execute(Command command);
}
