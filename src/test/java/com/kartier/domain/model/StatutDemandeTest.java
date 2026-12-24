package com.kartier.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Machine d'états d'une demande (#21), telle que l'utilisent le web et le mobile : le prestataire
 * accepte, refuse ou termine ; le client peut annuler tant que la demande n'est pas acceptée.
 * Le tableau couvre les 16 couples (départ, cible) : aucune transition n'est implicite.
 */
class StatutDemandeTest {

    @ParameterizedTest(name = "{0} → {1} : {2}")
    @CsvSource(nullValues = "AUCUN", value = {
        "OUVERTE,  OUVERTE,  AUCUN",
        "OUVERTE,  EN_COURS, PRESTATAIRE",
        "OUVERTE,  TERMINEE, AUCUN",
        "OUVERTE,  ANNULEE,  CLIENT PRESTATAIRE",
        "EN_COURS, OUVERTE,  AUCUN",
        "EN_COURS, EN_COURS, AUCUN",
        "EN_COURS, TERMINEE, PRESTATAIRE",
        "EN_COURS, ANNULEE,  AUCUN",
        "TERMINEE, OUVERTE,  AUCUN",
        "TERMINEE, EN_COURS, AUCUN",
        "TERMINEE, TERMINEE, AUCUN",
        "TERMINEE, ANNULEE,  AUCUN",
        "ANNULEE,  OUVERTE,  AUCUN",
        "ANNULEE,  EN_COURS, AUCUN",
        "ANNULEE,  TERMINEE, AUCUN",
        "ANNULEE,  ANNULEE,  AUCUN",
    })
    @DisplayName("chaque transition existe ou non, et n'est permise qu'aux participants prévus")
    void tableDesTransitions(StatutDemande depart, StatutDemande cible, String autorises) {
        Set<ParticipantDemande> attendus = autorises == null ? Set.of()
            : Arrays.stream(autorises.split(" ")).map(ParticipantDemande::valueOf).collect(Collectors.toSet());

        assertThat(depart.autorisesVers(cible)).containsExactlyInAnyOrderElementsOf(attendus);
        assertThat(depart.suivantsPossibles().contains(cible)).isEqualTo(!attendus.isEmpty());
    }
}
