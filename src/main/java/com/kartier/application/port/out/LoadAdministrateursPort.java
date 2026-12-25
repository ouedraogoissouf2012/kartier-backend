package com.kartier.application.port.out;

import java.util.List;
import java.util.UUID;

/** Les administrateurs à prévenir quand un litige les requiert (#9). */
public interface LoadAdministrateursPort {

    /** Identifiants des administrateurs actifs, dans un ordre stable. */
    List<UUID> administrateursActifs();
}
