package com.kartier.domain.exception;

/** Aucun dossier de badge pour ce prestataire : il n'en a jamais demandé (#38). Traduit en 404. */
public final class CertificationIntrouvableException extends RessourceIntrouvableException {

    public CertificationIntrouvableException() {
        super(CodeRefus.CERTIFICATION_INTROUVABLE, "Ce prestataire n'a jamais demandé le badge « Artisan Certifié Kartier »");
    }
}
