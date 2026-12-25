package com.kartier.domain.model.matching;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.math.BigInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Fraction exacte de [0, 1] : la valeur normalisée de chaque métrique du score de matching (#13). */
class ProportionTest {

    @Test
    @DisplayName("stockée réduite : 2/4 et 1/2 sont égales")
    void reduite() {
        assertThat(Proportion.de(2, 4)).isEqualTo(Proportion.de(1, 2));
        assertThat(Proportion.de(2, 4).numerateur()).isEqualTo(BigInteger.ONE);
        assertThat(Proportion.de(2, 4).denominateur()).isEqualTo(BigInteger.TWO);
        assertThat(Proportion.de(0, 7)).isEqualTo(Proportion.ZERO);
        assertThat(Proportion.de(7, 7)).isEqualTo(Proportion.UN);
    }

    @Test
    @DisplayName("depuis deux décimaux exacts : (0,3 − 0,1) / 0,3 vaut exactement 2/3, sans erreur de virgule flottante")
    void depuisDesDecimaux() {
        Proportion p = Proportion.de(new BigDecimal("0.3").subtract(new BigDecimal("0.1")), new BigDecimal("0.3"));

        assertThat(p).isEqualTo(Proportion.de(2, 3));
    }

    @ParameterizedTest(name = "{0}/{1} → {2} %")
    @CsvSource({
        "0, 1, 0.0",
        "1, 1, 100.0",
        "1, 2, 50.0",
        "2, 3, 66.7",
        "1, 3, 33.3",
        "1, 8, 12.5",
        "1, 16, 6.3",
        "1, 400, 0.3",
        "1, 2000, 0.1",
        "1, 2001, 0.0",
    })
    @DisplayName("en pourcentage au dixième, la moitié vers le haut")
    void pourcentage(long numerateur, long denominateur, String attendu) {
        assertThat(Proportion.de(numerateur, denominateur).enPourcentageAuDixieme()).isEqualTo(new BigDecimal(attendu));
    }

    @ParameterizedTest(name = "{0}/{1} refusée")
    @CsvSource({
        "-1, 2",
        "3, 2",
        "1, 0",
        "0, 0",
        "1, -2",
    })
    @DisplayName("hors de [0, 1] ou dénominateur nul : refusée")
    void horsBornes(long numerateur, long denominateur) {
        assertThatThrownBy(() -> Proportion.de(numerateur, denominateur)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("décimaux hors de [0, 1] : refusés")
    void decimauxHorsBornes() {
        assertThatThrownBy(() -> Proportion.de(new BigDecimal("1.5"), BigDecimal.ONE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Proportion.de(new BigDecimal("-0.1"), BigDecimal.ONE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Proportion.de(BigDecimal.ZERO, BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }
}
