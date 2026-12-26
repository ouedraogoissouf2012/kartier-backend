package com.kartier.domain.model.cohorte;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Jalons de rétention (#17) : actif à J+N = au moins une interaction dans les 30 jours qui précèdent J+N, soit
 * [inscription + N − 30 jours, inscription + N jours[. Un jalon est observable pour une cohorte quand la fenêtre de son
 * dernier inscrit possible est close : le 1er du mois suivant + N jours.
 */
class JalonRetentionTest {

    @Test
    @DisplayName("J30, J60, J90, dans cet ordre ; fenêtre d'activité de 30 jours")
    void jalons() {
        assertThat(JalonRetention.values()).containsExactly(JalonRetention.J30, JalonRetention.J60, JalonRetention.J90);
        assertThat(JalonRetention.values()).extracting(JalonRetention::jours).containsExactly(30, 60, 90);
        assertThat(JalonRetention.FENETRE_JOURS).isEqualTo(30);
    }

    @ParameterizedTest(name = "{0} : [J+{1}, J+{2}[")
    @CsvSource({"J30, 0, 30", "J60, 30, 60", "J90, 60, 90"})
    @DisplayName("fenêtre de chaque jalon : les 30 jours qui le précèdent, début inclus, fin exclue")
    void fenetres(JalonRetention jalon, int debut, int fin) {
        assertThat(jalon.debutFenetreJours()).isEqualTo(debut);
        assertThat(jalon.finFenetreJours()).isEqualTo(fin);
        assertThat(jalon.finFenetreJours() - jalon.debutFenetreJours()).isEqualTo(JalonRetention.FENETRE_JOURS);
    }

    @Test
    @DisplayName("fenêtres contiguës et disjointes : chaque instant des 90 premiers jours appartient à un seul jalon")
    void fenetresContigues() {
        JalonRetention[] jalons = JalonRetention.values();
        assertThat(jalons[0].debutFenetreJours()).isZero();
        for (int i = 1; i < jalons.length; i++) {
            assertThat(jalons[i].debutFenetreJours()).isEqualTo(jalons[i - 1].finFenetreJours());
        }
    }

    @ParameterizedTest(name = "cohorte {0}, {1} : observable le {2}")
    @CsvSource({
        "2026-01, J30, 2026-03-03T00:00",
        "2026-01, J60, 2026-04-02T00:00",
        "2026-01, J90, 2026-05-02T00:00",
        // Décembre : le mois suivant est dans l'année suivante.
        "2026-12, J30, 2027-01-31T00:00",
        // Février d'une année bissextile : 29 jours.
        "2028-02, J30, 2028-03-31T00:00",
        "2028-01, J30, 2028-03-02T00:00",
        "2027-01, J30, 2027-03-03T00:00"
    })
    @DisplayName("observable le 1er du mois suivant + N jours : la fenêtre de l'inscrit de la dernière microseconde du mois est close")
    void observableLe(String mois, JalonRetention jalon, String attendu) {
        assertThat(jalon.observableLe(YearMonth.parse(mois))).isEqualTo(LocalDateTime.parse(attendu));
    }

    @Test
    @DisplayName("l'inscrit de la dernière microseconde du mois termine sa fenêtre au plus tard à l'instant où le jalon devient observable")
    void dernierInscrit() {
        YearMonth mois = YearMonth.of(2026, 3);
        LocalDateTime dernierInscrit = mois.atEndOfMonth().atTime(23, 59, 59, 999_999_000);
        for (JalonRetention jalon : JalonRetention.values()) {
            assertThat(dernierInscrit.plusDays(jalon.finFenetreJours())).isBefore(jalon.observableLe(mois));
            assertThat(dernierInscrit.plusDays(jalon.finFenetreJours()).plusNanos(1_000)).isEqualTo(jalon.observableLe(mois));
        }
    }

    @Test
    @DisplayName("mois absent : refusé")
    void moisAbsent() {
        assertThatThrownBy(() -> JalonRetention.J30.observableLe(null)).isInstanceOf(NullPointerException.class);
    }
}
