package com.kartier.domain.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.DisplayName;

import static org.assertj.core.api.Assertions.assertThat;

/** Montant lisible dans un message (#49, #5) : une seule écriture, pour les devis comme pour les séquestres. */
class FrancsCfaTest {

    @ParameterizedTest(name = "{0} → « {1} »")
    @CsvSource({"1, 1 FCFA", "999, 999 FCFA", "1000, 1 000 FCFA", "25000, 25 000 FCFA", "10000000, 10 000 000 FCFA"})
    @DisplayName("milliers groupés par une espace simple, indépendamment de la locale du serveur")
    void libelle(long montant, String attendu) {
        assertThat(FrancsCfa.libelle(montant)).isEqualTo(attendu);
    }
}
