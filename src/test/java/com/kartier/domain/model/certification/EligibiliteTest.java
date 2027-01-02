package com.kartier.domain.model.certification;

import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * L'éligibilité au badge se lit critère par critère (#38) : le prestataire doit savoir ce qui lui manque, pas
 * seulement qu'il lui manque quelque chose.
 */
class EligibiliteTest {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 2, 10, 0);

    private static DonneesEligibilite donnees(boolean kycValide, long joursDAnciennete, long evaluations, long sommeNotes) {
        return new DonneesEligibilite(kycValide, MAINTENANT.minusDays(joursDAnciennete),
            new StatistiquesEvaluations(evaluations, sommeNotes));
    }

    /** Un prestataire qui remplit tout : 4 critères sur 4. */
    private static DonneesEligibilite irreprochable() {
        return donnees(true, 120, 12, 12 * 5);
    }

    @Test
    @DisplayName("tous les critères remplis : l'éligibilité est complète et rien ne manque")
    void complete() {
        Eligibilite eligibilite = Eligibilite.evaluer(irreprochable(), MAINTENANT);

        assertThat(eligibilite.complete()).isTrue();
        assertThat(eligibilite.manquants()).isEmpty();
        assertThat(eligibilite.remplis()).containsExactlyInAnyOrder(CritereCertification.values());
    }

    @Test
    @DisplayName("KYC non validé : ce seul critère manque, les autres restent acquis")
    void kycNonValide() {
        Eligibilite eligibilite = Eligibilite.evaluer(donnees(false, 120, 12, 60), MAINTENANT);

        assertThat(eligibilite.complete()).isFalse();
        assertThat(eligibilite.manquants()).containsExactly(CritereCertification.KYC_VALIDE);
    }

    @Test
    @DisplayName("l'ancienneté se compte à la journée près : la veille du seuil manque, le jour du seuil suffit")
    void ancienneteAuJourPres() {
        long seuil = CritereCertification.ANCIENNETE_MINIMALE.toDays();

        assertThat(Eligibilite.evaluer(donnees(true, seuil - 1, 12, 60), MAINTENANT).manquants())
            .containsExactly(CritereCertification.ANCIENNETE);
        assertThat(Eligibilite.evaluer(donnees(true, seuil, 12, 60), MAINTENANT).manquants()).isEmpty();
    }

    @Test
    @DisplayName("le nombre d'évaluations se compte au seuil exact")
    void nombreDEvaluationsAuSeuil() {
        long seuil = CritereCertification.EVALUATIONS_MINIMALES;

        assertThat(Eligibilite.evaluer(donnees(true, 120, seuil - 1, (seuil - 1) * 5), MAINTENANT).manquants())
            .containsExactly(CritereCertification.EVALUATIONS);
        assertThat(Eligibilite.evaluer(donnees(true, 120, seuil, seuil * 5), MAINTENANT).manquants()).isEmpty();
    }

    /**
     * La moyenne se compare sans virgule flottante : 4,0 pile suffit, et 3,999… ne passe pas. Avec un double,
     * 10 notes dont la somme est 39 donnent 3,9000000000000004 : la comparaison resterait juste, mais la règle
     * serait illisible. L'égalité exacte est ici le cas limite qui compte.
     */
    @Test
    @DisplayName("la note moyenne se compare exactement : 4,0 pile suffit, un dixième en dessous ne suffit pas")
    void noteMoyenneExacte() {
        int seuil = CritereCertification.NOTE_MOYENNE_MINIMALE;

        assertThat(Eligibilite.evaluer(donnees(true, 120, 10, 10 * seuil), MAINTENANT).manquants())
            .as("moyenne de 4,0 exactement")
            .isEmpty();
        assertThat(Eligibilite.evaluer(donnees(true, 120, 10, 10 * seuil - 1), MAINTENANT).manquants())
            .as("moyenne de 3,9")
            .containsExactly(CritereCertification.NOTE_MOYENNE);
    }

    @Test
    @DisplayName("sans aucune évaluation, la note n'est pas réputée acquise : deux critères manquent")
    void aucuneEvaluation() {
        Eligibilite eligibilite = Eligibilite.evaluer(donnees(true, 120, 0, 0), MAINTENANT);

        assertThat(eligibilite.manquants())
            .containsExactlyInAnyOrder(CritereCertification.EVALUATIONS, CritereCertification.NOTE_MOYENNE);
    }

    @Test
    @DisplayName("un compte créé dans le futur n'est pas ancien")
    void compteDansLeFutur() {
        Eligibilite eligibilite = Eligibilite.evaluer(donnees(true, -1, 12, 60), MAINTENANT);

        assertThat(eligibilite.manquants()).containsExactly(CritereCertification.ANCIENNETE);
    }

    @Test
    @DisplayName("les critères remplis ne se modifient pas depuis l'extérieur")
    void remplisImmuables() {
        Eligibilite eligibilite = Eligibilite.evaluer(irreprochable(), MAINTENANT);

        assertThatThrownBy(() -> eligibilite.remplis().remove(CritereCertification.KYC_VALIDE))
            .isInstanceOf(UnsupportedOperationException.class);
    }
}
