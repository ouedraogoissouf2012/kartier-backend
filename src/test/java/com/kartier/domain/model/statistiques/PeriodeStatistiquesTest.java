package com.kartier.domain.model.statistiques;

import com.kartier.domain.exception.PeriodeStatistiquesInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Périodes des statistiques d'un prestataire (#27) : tout son historique, ou une fenêtre glissante de 7, 30 ou 90 jours qui
 * finit à l'instant du calcul. Un ensemble fermé, une seule écriture par période.
 */
class PeriodeStatistiquesTest {

    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 26, 10, 0, 0, 123_456_000);

    @ParameterizedTest(name = "{0} : {1}")
    @CsvSource({"tout, TOUT", "7j, SEPT_JOURS", "30j, TRENTE_JOURS", "90j, QUATRE_VINGT_DIX_JOURS"})
    @DisplayName("chaque code désigne sa période")
    void codes(String code, PeriodeStatistiques attendue) {
        assertThat(PeriodeStatistiques.depuisCode(code)).isSameAs(attendue);
        assertThat(attendue.code()).isEqualTo(code);
    }

    @Test
    @DisplayName("ensemble fermé : tout, 7j, 30j, 90j, dans cet ordre ; tout est la période par défaut")
    void ensembleFerme() {
        assertThat(PeriodeStatistiques.values()).extracting(PeriodeStatistiques::code).containsExactly("tout", "7j", "30j", "90j");
        assertThat(PeriodeStatistiques.codesAcceptes()).isEqualTo("tout, 7j, 30j, 90j");
        assertThat(PeriodeStatistiques.CODE_PAR_DEFAUT).isEqualTo("tout");
        assertThat(PeriodeStatistiques.depuisCode(PeriodeStatistiques.CODE_PAR_DEFAUT)).isSameAs(PeriodeStatistiques.TOUT);
    }

    @ParameterizedTest(name = "« {0} »")
    @NullAndEmptySource
    @ValueSource(strings = {"TOUT", "Tout", " tout", "tout ", "toujours", "7", "7J", "30J", "7 j", " 7j", "7j ", "07j", "+7j",
        "-7j", "1j", "14j", "60j", "365j", "7d", "1w", "SEPT_JOURS", "P7D", "7j,30j", "*"})
    @DisplayName("toute autre écriture est refusée, avec les valeurs acceptées et sans la valeur reçue")
    void inconnue(String code) {
        assertThatThrownBy(() -> PeriodeStatistiques.depuisCode(code))
            .isInstanceOf(PeriodeStatistiquesInvalideException.class)
            .hasMessage("Période invalide : valeurs acceptées tout, 7j, 30j, 90j");
    }

    @Test
    @DisplayName("la valeur reçue n'apparaît jamais dans le message")
    void valeurRecueNonRenvoyee() {
        assertThatThrownBy(() -> PeriodeStatistiques.depuisCode("<script>alert(1)</script>"))
            .isInstanceOf(PeriodeStatistiquesInvalideException.class)
            .message().doesNotContain("script");
    }

    @Test
    @DisplayName("fenêtre glissante : le début est la fin moins 7, 30 ou 90 jours de 24 heures, à la microseconde près")
    void debutGlissant() {
        assertThat(PeriodeStatistiques.SEPT_JOURS.debutPour(FIN)).contains(LocalDateTime.of(2026, 12, 19, 10, 0, 0, 123_456_000));
        assertThat(PeriodeStatistiques.TRENTE_JOURS.debutPour(FIN)).contains(LocalDateTime.of(2026, 11, 26, 10, 0, 0, 123_456_000));
        assertThat(PeriodeStatistiques.QUATRE_VINGT_DIX_JOURS.debutPour(FIN))
            .contains(LocalDateTime.of(2026, 9, 27, 10, 0, 0, 123_456_000));
    }

    @Test
    @DisplayName("tout : aucune borne basse")
    void toutSansDebut() {
        assertThat(PeriodeStatistiques.TOUT.debutPour(FIN)).isEmpty();
    }

    @Test
    @DisplayName("fin absente : refusée, pour toute période")
    void finAbsente() {
        for (PeriodeStatistiques periode : PeriodeStatistiques.values()) {
            assertThatThrownBy(() -> periode.debutPour(null)).as(periode.code()).isInstanceOf(NullPointerException.class);
        }
    }
}
