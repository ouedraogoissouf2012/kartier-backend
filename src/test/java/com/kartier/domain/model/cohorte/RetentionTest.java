package com.kartier.domain.model.cohorte;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rétention d'un segment de cohorte à un jalon (#17) : mesurée seulement quand le jalon est observable pour tout le mois
 * (jamais 0 % pour une mesure pas encore possible), en %, au dixième, la moitié vers le haut.
 */
class RetentionTest {

    private static final YearMonth JANVIER = YearMonth.of(2026, 1);
    /** J30 de janvier 2026 : observable le 2026-03-03 à minuit. */
    private static final LocalDateTime OBSERVABLE_J30 = LocalDateTime.of(2026, 3, 3, 0, 0);

    @Test
    @DisplayName("à l'instant exact où le jalon devient observable : mesurée")
    void observable() {
        assertThat(Retention.mesurer(JalonRetention.J30, JANVIER, OBSERVABLE_J30, 8, 2)).isEqualTo(
            new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, 2L, new BigDecimal("25.0")));
    }

    @Test
    @DisplayName("une microseconde avant : en cours, ni actifs ni taux (jamais 0 % pour une mesure pas encore possible)")
    void enCours() {
        assertThat(Retention.mesurer(JalonRetention.J30, JANVIER, OBSERVABLE_J30.minusNanos(1_000), 8, 2)).isEqualTo(
            new Retention(JalonRetention.J30, StatutRetention.EN_COURS, OBSERVABLE_J30, null, null));
        assertThat(Retention.mesurer(JalonRetention.J30, JANVIER, OBSERVABLE_J30.minusNanos(1_000), 8, 0).statut())
            .isEqualTo(StatutRetention.EN_COURS);
    }

    @Test
    @DisplayName("aucun inscrit : sans inscrit une fois observable, en cours avant (des inscrits peuvent encore arriver)")
    void sansInscrit() {
        assertThat(Retention.mesurer(JalonRetention.J60, JANVIER, LocalDateTime.of(2026, 12, 25, 10, 0), 0, 0)).isEqualTo(
            new Retention(JalonRetention.J60, StatutRetention.SANS_INSCRIT, LocalDateTime.of(2026, 4, 2, 0, 0), null, null));
        assertThat(Retention.mesurer(JalonRetention.J60, JANVIER, LocalDateTime.of(2026, 1, 20, 10, 0), 0, 0).statut())
            .isEqualTo(StatutRetention.EN_COURS);
    }

    @ParameterizedTest(name = "{0} actifs sur {1} → {2} %")
    @CsvSource({
        "0, 5, 0.0",
        "5, 5, 100.0",
        "1, 2, 50.0",
        // Au dixième, la moitié vers le haut : 1/3 = 33,33… ; 2/3 = 66,66… ; 1/16 = 6,25 ; 3/16 = 18,75 ; 1/8 = 12,5.
        "1, 3, 33.3",
        "2, 3, 66.7",
        "1, 16, 6.3",
        "3, 16, 18.8",
        "1, 8, 12.5",
        "1, 1000000, 0.0",
        "999999, 1000000, 100.0",
        "1, 1, 100.0"
    })
    @DisplayName("taux = 100 × actifs / inscrits, au dixième, la moitié vers le haut, en décimal exact")
    void taux(long actifs, long inscrits, String attendu) {
        Retention retention = Retention.mesurer(JalonRetention.J30, JANVIER, OBSERVABLE_J30, inscrits, actifs);

        assertThat(retention.taux()).isEqualTo(new BigDecimal(attendu));
        assertThat(retention.actifs()).isEqualTo(actifs);
        assertThat(Retention.taux(actifs, inscrits)).isEqualTo(new BigDecimal(attendu));
    }

    @Test
    @DisplayName("effectifs incohérents : refusés, même si le jalon n'est pas encore observable")
    void effectifsIncoherents() {
        for (LocalDateTime instant : new LocalDateTime[] {OBSERVABLE_J30, OBSERVABLE_J30.minusDays(1)}) {
            assertThatThrownBy(() -> Retention.mesurer(JalonRetention.J30, JANVIER, instant, 3, 4))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> Retention.mesurer(JalonRetention.J30, JANVIER, instant, 3, -1))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> Retention.mesurer(JalonRetention.J30, JANVIER, instant, -1, 0))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("une mesure a ses actifs et son taux, et elle seule")
    void invariants() {
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, null, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, 1L, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, null, BigDecimal.TEN))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.EN_COURS, OBSERVABLE_J30, 0L, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.SANS_INSCRIT, OBSERVABLE_J30, null,
            new BigDecimal("0.0"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("taux hors de [0, 100], hors du dixième, ou actifs négatifs : refusés")
    void bornes() {
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, 1L,
            new BigDecimal("100.1"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, 1L,
            new BigDecimal("-0.1"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, 1L,
            new BigDecimal("50"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, 1L,
            new BigDecimal("50.00"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, -1L,
            new BigDecimal("0.0"))).isInstanceOf(IllegalArgumentException.class);
        assertThat(new Retention(JalonRetention.J30, StatutRetention.MESUREE, OBSERVABLE_J30, 0L, new BigDecimal("0.0")).taux())
            .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("jalon, statut ou date d'observation absents : refusés")
    void absents() {
        assertThatThrownBy(() -> new Retention(null, StatutRetention.EN_COURS, OBSERVABLE_J30, null, null))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, null, OBSERVABLE_J30, null, null))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Retention(JalonRetention.J30, StatutRetention.EN_COURS, null, null, null))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Retention.mesurer(JalonRetention.J30, JANVIER, null, 1, 0))
            .isInstanceOf(NullPointerException.class);
    }
}
