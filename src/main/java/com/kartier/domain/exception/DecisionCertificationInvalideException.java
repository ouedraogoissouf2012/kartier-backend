package com.kartier.domain.exception;

import com.kartier.domain.model.certification.Certification;

/** Action d'un administrateur sur un dossier de certification refusée par le domaine (#38), traduite en 400. */
public final class DecisionCertificationInvalideException extends SaisieInvalideException {

    private DecisionCertificationInvalideException(String message) {
        super(CodeRefus.DECISION_CERTIFICATION_INVALIDE, message);
    }

    /** Un administrateur ne prononce que EN_REVUE, CERTIFIEE ou REFUSEE. */
    public static DecisionCertificationInvalideException cibleAttendue() {
        return new DecisionCertificationInvalideException(
            "Action invalide : EN_REVUE, CERTIFIEE ou REFUSEE attendu");
    }

    public static DecisionCertificationInvalideException motifObligatoire() {
        return new DecisionCertificationInvalideException("Le motif est obligatoire pour refuser une demande de badge");
    }

    public static DecisionCertificationInvalideException motifTropLong(int longueur) {
        return new DecisionCertificationInvalideException(
            "Le motif dépasse " + Certification.MOTIF_LONGUEUR_MAX + " caractères (" + longueur + ")");
    }

    public static DecisionCertificationInvalideException motifAvecCaractereDeControle() {
        return new DecisionCertificationInvalideException("Le motif contient un caractère de contrôle non autorisé");
    }

    /** Un motif n'accompagne qu'un refus : ailleurs, il ne serait jamais lu. */
    public static DecisionCertificationInvalideException motifReserveAuRefus() {
        return new DecisionCertificationInvalideException("Un motif n'accompagne qu'un refus");
    }
}
