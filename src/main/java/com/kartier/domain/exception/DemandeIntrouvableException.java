package com.kartier.domain.exception;

import java.util.UUID;

/** Aucune demande ne porte cet identifiant. */
public class DemandeIntrouvableException extends RessourceIntrouvableException {

    private final UUID demandeId;

    public DemandeIntrouvableException(UUID demandeId) {
        super("Demande introuvable");
        this.demandeId = demandeId;
    }

    public UUID getDemandeId() {
        return demandeId;
    }
}
