package com.kartier.application.service;

import com.kartier.application.port.in.ListerReglementsATransmettreUseCase;
import com.kartier.application.port.out.LoadSequestrePort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Ordres de règlement à transmettre au prestataire de paiement (#5). Chacun est transmis dans sa propre transaction
 * ({@code TransmettreReglementService}).
 */
@Service
@Transactional(readOnly = true)
public class ListerReglementsATransmettreService implements ListerReglementsATransmettreUseCase {

    /** Ordres transmis par passage, au plus : le reste l'est au passage suivant, le plus anciennement réglé d'abord. */
    static final int TAILLE_DU_LOT = 200;

    private final LoadSequestrePort loadSequestrePort;

    public ListerReglementsATransmettreService(LoadSequestrePort loadSequestrePort) {
        this.loadSequestrePort = loadSequestrePort;
    }

    @Override
    public List<UUID> execute() {
        return loadSequestrePort.findIdsReglementATransmettre(TAILLE_DU_LOT);
    }
}
