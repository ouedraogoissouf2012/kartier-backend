package com.kartier.domain.vo;

import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.SaisieInvalideException;
import com.kartier.domain.exception.TarifInvalideException;
import com.kartier.domain.model.Devis;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tarif d'un service (#33, ADR 0014) : un nombre entier de francs CFA, de 1 à 10 000 000. L'absence de tarif (prix à
 * discuter) n'est pas un tarif : elle n'a pas d'instance.
 */
class TarifTest {

    private static final String MESSAGE =
        "Tarif invalide : un nombre entier de francs CFA est attendu, de 1 FCFA à 10 000 000 FCFA (sans tarif : prix à discuter)";

    @ParameterizedTest(name = "{0} FCFA")
    @ValueSource(longs = {1, 2, 15_000, 9_999_999, 10_000_000})
    @DisplayName("entier de 1 à 10 000 000 FCFA, bornes comprises : retenu tel quel")
    void dansLesBornes(long francs) {
        assertThat(new Tarif(francs).francsCfa()).isEqualTo(francs);
    }

    @ParameterizedTest(name = "{0} FCFA")
    @ValueSource(longs = {0, -1, -15_000, 10_000_001, Long.MAX_VALUE, Long.MIN_VALUE})
    @DisplayName("nul, négatif ou au-delà de 10 000 000 FCFA : refusé (400 TARIF_INVALIDE), sans renvoyer la valeur reçue")
    void horsDesBornes(long francs) {
        assertThatThrownBy(() -> new Tarif(francs))
            .isInstanceOf(TarifInvalideException.class)
            .isInstanceOf(SaisieInvalideException.class)
            .hasMessage(MESSAGE)
            .satisfies(e -> assertThat(((TarifInvalideException) e).getCode()).isEqualTo(CodeRefus.TARIF_INVALIDE));
    }

    @Test
    @DisplayName("mêmes bornes qu'un devis : un tarif annoncé reste un montant qu'un devis peut proposer")
    void bornesDuDevis() {
        assertThat(Tarif.MIN_XOF).isEqualTo(Devis.MONTANT_MIN_XOF).isEqualTo(1L);
        assertThat(Tarif.MAX_XOF).isEqualTo(Devis.MONTANT_MAX_XOF).isEqualTo(10_000_000L);
    }

    @Test
    @DisplayName("saisie absente : aucun tarif, le prix est à discuter")
    void saisieAbsente() {
        assertThat(Tarif.facultatif(null)).isEmpty();
    }

    @ParameterizedTest(name = "« {0} » → {1} FCFA")
    @CsvSource({
        "15000, 15000",
        // Un nombre décimal de Dart (15000.0) ou une écriture scientifique : la valeur est entière, elle est acceptée.
        "15000.0, 15000",
        "15000.000, 15000",
        "1.5E4, 15000",
        "1E+7, 10000000",
        "1, 1",
        "1.00, 1",
        "10000000, 10000000",
    })
    @DisplayName("saisie entière, quelle que soit son écriture : le tarif de cette valeur")
    void saisieEntiere(String saisie, long francs) {
        assertThat(Tarif.facultatif(new BigDecimal(saisie))).contains(new Tarif(francs));
    }

    @ParameterizedTest(name = "« {0} »")
    @ValueSource(strings = {"0", "0.0", "-0", "-1", "-15000", "0.4", "0.99", "1.5", "15000.5", "15000.01", "9999999.9",
        "10000000.1", "10000001", "1E+8", "1E+1000000000", "1E-1000000000", "-1E+1000000000", "123456789012345678901234567890"})
    @DisplayName("saisie décimale, nulle, négative ou au-delà du maximum (même immense) : refusée, jamais arrondie")
    void saisieRefusee(String saisie) {
        BigDecimal valeur = new BigDecimal(saisie);

        assertThatThrownBy(() -> Tarif.facultatif(valeur))
            .isInstanceOf(TarifInvalideException.class)
            .hasMessage(MESSAGE);
    }
}
