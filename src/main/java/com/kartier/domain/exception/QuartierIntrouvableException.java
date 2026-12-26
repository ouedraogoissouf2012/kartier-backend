package com.kartier.domain.exception;

import java.util.UUID;

/** Aucun quartier ne porte cet identifiant (surge pricing, #14). Traduite en 404. */
public class QuartierIntrouvableException extends RessourceIntrouvableException {

    private final UUID quartierId;

    public QuartierIntrouvableException(UUID quartierId) {
        super(CodeRefus.QUARTIER_INTROUVABLE, "Quartier introuvable");
        this.quartierId = quartierId;
    }

    public UUID getQuartierId() {
        return quartierId;
    }
}
