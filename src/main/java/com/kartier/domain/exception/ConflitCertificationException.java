package com.kartier.domain.exception;

import com.kartier.domain.model.certification.CritereCertification;
import com.kartier.domain.model.certification.StatutCertification;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * L'état du prestataire ou de son dossier ne permet pas l'opération demandée sur le badge (#38), traduit en 409 :
 * critères non remplis, demande pendant l'examen, demande après certification, nouvelle demande trop tôt après un
 * refus, transition administrative impossible, ou modification concurrente détectée à l'enregistrement. Chaque cas a
 * son {@link CodeRefus} (#28).
 */
public final class ConflitCertificationException extends ConflitException {

    private ConflitCertificationException(CodeRefus code, String message) {
        super(code, message);
    }

    /**
     * Demande d'un prestataire qui ne remplit pas tous les critères. Le message les énumère : sans eux, le
     * prestataire ne saurait pas quoi corriger.
     */
    public static ConflitCertificationException criteresNonRemplis(Set<CritereCertification> manquants) {
        String liste = manquants.stream().map(CritereCertification::libelle).collect(Collectors.joining(", "));
        return new ConflitCertificationException(CodeRefus.CRITERES_CERTIFICATION_NON_REMPLIS,
            "Le badge « Artisan Certifié Kartier » demande encore : " + liste);
    }

    /** Demande pendant l'examen de la précédente. */
    public static ConflitCertificationException examenEnCours() {
        return new ConflitCertificationException(CodeRefus.CERTIFICATION_EN_COURS,
            "Votre demande de badge est en cours d'examen : attendez la décision avant d'en déposer une autre");
    }

    /** Demande d'un prestataire déjà certifié. */
    public static ConflitCertificationException dejaCertifie() {
        return new ConflitCertificationException(CodeRefus.DEJA_CERTIFIE,
            "Vous portez déjà le badge « Artisan Certifié Kartier » : aucune nouvelle demande n'est nécessaire");
    }

    /** Nouvelle demande avant la fin du délai qui suit un refus. */
    public static ConflitCertificationException nouvelleDemandeTropTot(LocalDateTime possibleLe) {
        return new ConflitCertificationException(CodeRefus.NOUVELLE_DEMANDE_TROP_TOT,
            "Votre demande a été refusée : vous pourrez en déposer une nouvelle à partir du " + possibleLe.toLocalDate());
    }

    /** Prise en revue ou décision sur un dossier dont l'état ne l'admet pas. */
    public static ConflitCertificationException transitionImpossible(StatutCertification actuel, StatutCertification cible) {
        return new ConflitCertificationException(CodeRefus.TRANSITION_CERTIFICATION_IMPOSSIBLE,
            "Ce dossier est " + actuel.libelle() + " : il ne peut pas passer à « " + cible.libelle() + " »");
    }

    /** Une autre requête a modifié le dossier entre sa lecture et l'enregistrement. */
    public static ConflitCertificationException dossierModifie() {
        return new ConflitCertificationException(CodeRefus.MODIFICATION_CONCURRENTE,
            "Ce dossier vient d'être modifié : rechargez-le avant de recommencer");
    }

    /** Une autre requête a enregistré la première demande du même compte entre sa lecture et l'enregistrement. */
    public static ConflitCertificationException demandeConcurrente() {
        return new ConflitCertificationException(CodeRefus.MODIFICATION_CONCURRENTE,
            "Une demande de badge vient d'être déposée pour ce compte : rechargez votre dossier");
    }
}
