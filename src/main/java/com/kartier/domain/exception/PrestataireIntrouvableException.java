package com.kartier.domain.exception;

import java.util.UUID;

/**
 * Aucun prestataire ne porte cet identifiant : compte inexistant, ou compte qui n'est pas prestataire.
 * Les deux cas reçoivent le même message, pour ne pas révéler l'existence d'un compte.
 */
public class PrestataireIntrouvableException extends RessourceIntrouvableException {

    private final UUID prestataireId;

    public PrestataireIntrouvableException(UUID prestataireId) {
        super(CodeRefus.PRESTATAIRE_INTROUVABLE, "Prestataire introuvable");
        this.prestataireId = prestataireId;
    }

    public UUID getPrestataireId() {
        return prestataireId;
    }
}
