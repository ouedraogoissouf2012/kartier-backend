package com.kartier.domain.exception;

import com.kartier.domain.model.kyc.DossierKyc;

/** Décision d'un administrateur refusée par le domaine (#8), traduite en 400. */
public class DecisionKycInvalideException extends SaisieInvalideException {

    private DecisionKycInvalideException(String message) {
        super(CodeRefus.DECISION_KYC_INVALIDE, message);
    }

    /** Un administrateur ne prononce que APPROVED ou REJECTED. */
    public static DecisionKycInvalideException decisionAttendue() {
        return new DecisionKycInvalideException("Décision invalide : APPROVED ou REJECTED attendu");
    }

    public static DecisionKycInvalideException motifObligatoire() {
        return new DecisionKycInvalideException("Le motif est obligatoire pour refuser une pièce d'identité");
    }

    public static DecisionKycInvalideException motifTropLong(int longueur) {
        return new DecisionKycInvalideException(
            "Le motif dépasse " + DossierKyc.MOTIF_LONGUEUR_MAX + " caractères (" + longueur + ")");
    }

    public static DecisionKycInvalideException motifAvecCaractereDeControle() {
        return new DecisionKycInvalideException("Le motif contient un caractère de contrôle non autorisé");
    }

    /** Un motif accompagnant une validation serait ambigu : affiché au prestataire comme un refus ? */
    public static DecisionKycInvalideException motifReserveAuRefus() {
        return new DecisionKycInvalideException("Un motif n'accompagne qu'un refus");
    }
}
