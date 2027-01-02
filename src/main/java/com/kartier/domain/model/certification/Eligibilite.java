package com.kartier.domain.model.certification;

import com.kartier.domain.model.trustscore.StatistiquesEvaluations;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Éligibilité d'un prestataire au badge (#38) : lesquels des {@link CritereCertification} il remplit, à un instant
 * donné. Le détail, et pas seulement un oui ou un non : le prestataire doit savoir ce qui lui manque, et le frontend
 * l'affiche sans le rédiger ({@link CritereCertification#libelle()}).
 *
 * <p>L'éligibilité n'est pas un droit au badge : elle ouvre la demande, que seul un administrateur tranche.
 */
public record Eligibilite(Set<CritereCertification> remplis) {

    public Eligibilite {
        Objects.requireNonNull(remplis, "remplis");
        EnumSet<CritereCertification> copie = EnumSet.noneOf(CritereCertification.class);
        copie.addAll(remplis);
        remplis = Collections.unmodifiableSet(copie);
    }

    /**
     * Les critères remplis par {@code donnees} à l'instant {@code maintenant}.
     *
     * <p>La note se compare sans virgule flottante : {@code somme / nombre >= seuil} s'écrit
     * {@code somme >= nombre * seuil}, ce qui est exact pour des entiers. Avec un {@code double}, une moyenne de 4,0
     * pile pourrait se présenter comme 3,9999999999999996 et fermer la demande d'un prestataire qui remplit le
     * critère.
     */
    public static Eligibilite evaluer(DonneesEligibilite donnees, LocalDateTime maintenant) {
        Objects.requireNonNull(donnees, "donnees");
        Objects.requireNonNull(maintenant, "maintenant");

        Set<CritereCertification> remplis = EnumSet.noneOf(CritereCertification.class);
        if (donnees.kycValide()) {
            remplis.add(CritereCertification.KYC_VALIDE);
        }
        if (!donnees.inscritLe().plus(CritereCertification.ANCIENNETE_MINIMALE).isAfter(maintenant)) {
            remplis.add(CritereCertification.ANCIENNETE);
        }
        StatistiquesEvaluations evaluations = donnees.evaluations();
        if (evaluations.nombre() >= CritereCertification.EVALUATIONS_MINIMALES) {
            remplis.add(CritereCertification.EVALUATIONS);
        }
        // Sans aucune évaluation, la moyenne n'existe pas : le critère n'est pas réputé acquis par défaut.
        if (evaluations.nombre() > 0
            && evaluations.sommeNotes() >= Math.multiplyExact(evaluations.nombre(), CritereCertification.NOTE_MOYENNE_MINIMALE)) {
            remplis.add(CritereCertification.NOTE_MOYENNE);
        }
        return new Eligibilite(remplis);
    }

    /** Tous les critères sont remplis : la demande est ouverte. */
    public boolean complete() {
        return remplis.size() == CritereCertification.values().length;
    }

    /** Vrai si ce critère est rempli. */
    public boolean remplit(CritereCertification critere) {
        return remplis.contains(critere);
    }

    /** Les critères qui manquent, dans l'ordre de déclaration de l'énumération ; vide si l'éligibilité est complète. */
    public Set<CritereCertification> manquants() {
        EnumSet<CritereCertification> manquants = EnumSet.allOf(CritereCertification.class);
        manquants.removeAll(remplis);
        return Collections.unmodifiableSet(manquants);
    }
}
