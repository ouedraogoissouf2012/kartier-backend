package com.kartier.domain.exception;

/**
 * Aucune pièce d'identité enregistrée pour cet utilisateur (#8), traduite en 404 : compte inexistant, compte qui
 * n'est pas prestataire, ou prestataire qui n'a encore rien soumis. Ce refus ne s'adresse qu'à un administrateur.
 */
public class DossierKycIntrouvableException extends RessourceIntrouvableException {
    public DossierKycIntrouvableException() {
        super(CodeRefus.DOSSIER_KYC_INTROUVABLE, "Aucune pièce d'identité soumise par cet utilisateur");
    }
}
