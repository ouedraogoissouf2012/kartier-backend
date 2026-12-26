package com.kartier.domain.exception;

import com.kartier.domain.model.kyc.StatutKyc;

/**
 * L'état du dossier KYC ne permet pas l'opération (#8), traduit en 409 : soumission pendant l'examen ou après
 * validation, décision sur un dossier qui n'est plus en attente, ou modification concurrente détectée à
 * l'enregistrement. Recharger le dossier avant de recommencer. Chaque cas a son {@link CodeRefus} (#28).
 */
public final class ConflitKycException extends ConflitException {

    private ConflitKycException(CodeRefus code, String message) {
        super(code, message);
    }

    /** Soumission pendant l'examen de la pièce précédente. */
    public static ConflitKycException examenEnCours() {
        return new ConflitKycException(CodeRefus.KYC_EN_COURS_D_EXAMEN,
            "Votre pièce d'identité est en cours d'examen : attendez la décision avant d'en soumettre une autre");
    }

    /** Soumission après validation : définitive. */
    public static ConflitKycException identiteDejaVerifiee() {
        return new ConflitKycException(CodeRefus.IDENTITE_DEJA_VERIFIEE,
            "Votre identité est déjà vérifiée : aucune nouvelle pièce n'est nécessaire");
    }

    /** Décision d'un administrateur sur un dossier qui n'est pas en attente. */
    public static ConflitKycException dejaDecide(StatutKyc statut) {
        return new ConflitKycException(CodeRefus.DOSSIER_KYC_DEJA_DECIDE,
            "Ce dossier est " + statut.libelle() + " : seul un dossier en attente peut être validé ou refusé");
    }

    /** Une autre requête a modifié le dossier entre sa lecture et l'enregistrement. */
    public static ConflitKycException dossierModifie() {
        return new ConflitKycException(CodeRefus.MODIFICATION_CONCURRENTE,
            "Ce dossier vient d'être modifié : rechargez-le avant de recommencer");
    }

    /** Une autre requête a enregistré la première pièce du même compte entre sa lecture et l'enregistrement. */
    public static ConflitKycException soumissionConcurrente() {
        return new ConflitKycException(CodeRefus.MODIFICATION_CONCURRENTE,
            "Une pièce d'identité vient d'être soumise pour ce compte : rechargez votre dossier");
    }
}
