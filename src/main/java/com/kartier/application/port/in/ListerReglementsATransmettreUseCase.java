package com.kartier.application.port.in;

import java.util.List;
import java.util.UUID;

/** Séquestres réglés dont l'ordre de règlement attend d'être transmis au prestataire de paiement (#5) : un lot borné. */
public interface ListerReglementsATransmettreUseCase {

    List<UUID> execute();
}
