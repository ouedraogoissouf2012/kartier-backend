package com.kartier.domain.model.heatmap;

import com.kartier.domain.exception.PeriodeHeatmapInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Périodes de la heatmap (#15) : un ensemble fermé de fenêtres glissantes, une seule écriture par période. */
class PeriodeHeatmapTest {

    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_000);

    @ParameterizedTest(name = "{0} : {1}, {2} jours")
    @CsvSource({"7j, SEPT_JOURS, 7", "30j, TRENTE_JOURS, 30", "90j, QUATRE_VINGT_DIX_JOURS, 90"})
    @DisplayName("chaque code désigne sa période et sa durée, en jours de 24 heures")
    void codes(String code, PeriodeHeatmap attendue, int jours) {
        assertThat(PeriodeHeatmap.depuisCode(code)).isSameAs(attendue);
        assertThat(attendue.code()).isEqualTo(code);
        assertThat(attendue.duree()).isEqualTo(Duration.ofDays(jours)).isEqualTo(Duration.ofHours(24L * jours));
    }

    @Test
    @DisplayName("ensemble fermé : 7j, 30j, 90j, dans cet ordre")
    void ensembleFerme() {
        assertThat(PeriodeHeatmap.values()).extracting(PeriodeHeatmap::code).containsExactly("7j", "30j", "90j");
        assertThat(PeriodeHeatmap.codesAcceptes()).isEqualTo("7j, 30j, 90j");
    }

    @ParameterizedTest(name = "« {0} »")
    @NullAndEmptySource
    @ValueSource(strings = {"7", "7J", "30J", "7 j", " 7j", "7j ", "07j", "+7j", "-7j", "1j", "14j", "60j", "365j", "7d",
        "1w", "SEPT_JOURS", "sept_jours", "P7D", "7j,30j"})
    @DisplayName("toute autre écriture est refusée, avec les valeurs acceptées et sans la valeur reçue")
    void inconnue(String code) {
        assertThatThrownBy(() -> PeriodeHeatmap.depuisCode(code))
            .isInstanceOf(PeriodeHeatmapInvalideException.class)
            .hasMessage("Période invalide : valeurs acceptées 7j, 30j, 90j");
    }

    @Test
    @DisplayName("la valeur reçue n'apparaît jamais dans le message")
    void valeurRecueNonRenvoyee() {
        assertThatThrownBy(() -> PeriodeHeatmap.depuisCode("<script>alert(1)</script>"))
            .isInstanceOf(PeriodeHeatmapInvalideException.class)
            .message().doesNotContain("script");
    }

    @Test
    @DisplayName("fenêtre glissante : le début est la fin moins la durée, à la microseconde près")
    void debutGlissant() {
        assertThat(PeriodeHeatmap.SEPT_JOURS.debutPour(FIN)).isEqualTo(LocalDateTime.of(2026, 12, 18, 10, 0, 0, 123_456_000));
        assertThat(PeriodeHeatmap.TRENTE_JOURS.debutPour(FIN)).isEqualTo(LocalDateTime.of(2026, 11, 25, 10, 0, 0, 123_456_000));
        assertThat(PeriodeHeatmap.QUATRE_VINGT_DIX_JOURS.debutPour(FIN))
            .isEqualTo(LocalDateTime.of(2026, 9, 26, 10, 0, 0, 123_456_000));
    }

    @Test
    @DisplayName("fin absente : refusée")
    void finAbsente() {
        assertThatThrownBy(() -> PeriodeHeatmap.SEPT_JOURS.debutPour(null)).isInstanceOf(NullPointerException.class);
    }
}
