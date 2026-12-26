package com.kartier.domain.model.kyc;

/**
 * Statut de la vérification d'identité d'un prestataire (#8).
 *
 * <ul>
 *   <li>{@code NOT_SUBMITTED} : rien soumis ; jamais enregistré en base (absence de dossier) ;</li>
 *   <li>{@code PENDING} : pièce soumise, en attente d'examen ; le document examiné est figé ;</li>
 *   <li>{@code APPROVED} : identité validée par un administrateur ; définitif ;</li>
 *   <li>{@code REJECTED} : pièce refusée, avec un motif ; le prestataire peut en soumettre une autre.</li>
 * </ul>
 * Les {@code switch} exhaustifs obligent à trancher pour tout nouveau statut (et à aligner la contrainte
 * {@code ck_kyc_statut} de V15).
 */
public enum StatutKyc {
    NOT_SUBMITTED,
    PENDING,
    APPROVED,
    REJECTED;

    /** Libellé présentable dans un message à l'utilisateur (#28) : « ce dossier est validé ». */
    public String libelle() {
        return switch (this) {
            case NOT_SUBMITTED -> "sans pièce soumise";
            case PENDING -> "en attente";
            case APPROVED -> "validé";
            case REJECTED -> "refusé";
        };
    }

    /**
     * Une pièce se soumet si l'on n'en a jamais soumis, ou si la précédente a été refusée. Jamais pendant l'examen :
     * l'administrateur doit décider sur le document qu'il a vu, pas sur un document remplacé entre-temps.
     */
    public boolean permetSoumission() {
        return switch (this) {
            case NOT_SUBMITTED, REJECTED -> true;
            case PENDING, APPROVED -> false;
        };
    }

    /** Un administrateur ne prononce que ces statuts. */
    public boolean estUneDecision() {
        return switch (this) {
            case APPROVED, REJECTED -> true;
            case NOT_SUBMITTED, PENDING -> false;
        };
    }
}
