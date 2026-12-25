package com.kartier.infrastructure.paiement;

import com.kartier.application.port.out.ReglementSequestrePort;
import com.kartier.domain.model.sequestre.OrdreReglement;
import org.springframework.stereotype.Component;

/**
 * {@link ReglementSequestrePort} tant qu'aucun prestataire de paiement n'est intégré (#4, en attente des clés sandbox) :
 * rien n'est jamais transmis, chaque ordre reste à transmettre, et l'application démarre sans aucune configuration de
 * paiement. L'adapter du prestataire de paiement (#4) remplacera ce composant.
 *
 * <p>Sans lui, aucun séquestre ne peut d'ailleurs détenir de fonds : seul le prestataire de paiement confirme un
 * encaissement ({@code EnregistrerEncaissementUseCase}).
 */
@Component
public class ReglementSequestreNonConfigure implements ReglementSequestrePort {

    static final String RAISON = "aucun prestataire de paiement n'est configuré (#4)";

    @Override
    public ResultatTransmission transmettre(OrdreReglement ordre) {
        return new Indisponible(RAISON);
    }
}
