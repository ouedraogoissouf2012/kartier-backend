package com.kartier.domain.model.kyc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Statuts KYC de l'issue #8 et les deux questions qu'on leur pose. */
class StatutKycTest {

    @ParameterizedTest(name = "{0} permet une soumission : {1}")
    @CsvSource({"NOT_SUBMITTED, true", "REJECTED, true", "PENDING, false", "APPROVED, false"})
    @DisplayName("on soumet une pièce si l'on n'en a jamais soumis ou si elle a été refusée ; jamais pendant l'examen ni après validation")
    void permetSoumission(StatutKyc statut, boolean permise) {
        assertThat(statut.permetSoumission()).isEqualTo(permise);
    }

    @ParameterizedTest(name = "{0} est une décision : {1}")
    @CsvSource({"APPROVED, true", "REJECTED, true", "NOT_SUBMITTED, false", "PENDING, false"})
    @DisplayName("un administrateur ne prononce que APPROVED ou REJECTED")
    void estUneDecision(StatutKyc statut, boolean decision) {
        assertThat(statut.estUneDecision()).isEqualTo(decision);
    }
}
