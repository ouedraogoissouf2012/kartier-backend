package com.kartier.domain.model.cohorte;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static com.kartier.domain.model.cohorte.EffectifsCohorteTest.actifs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Segment d'une cohorte (ensemble, clients ou prestataires) : ses inscrits et sa rétention à chaque jalon (#17). */
class SegmentCohorteTest {

    private static final YearMonth SEPTEMBRE = YearMonth.of(2026, 9);
    /** Septembre 2026 : J30 et J60 observables (2026-10-31, 2026-11-30), J90 pas encore (2026-12-30). */
    private static final LocalDateTime CALCULE_LE = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_000);

    @Test
    @DisplayName("une rétention par jalon, dans l'ordre J30, J60, J90 ; chacune mesurée ou en cours selon son jalon")
    void mesurer() {
        SegmentCohorte segment = SegmentCohorte.mesurer(SEPTEMBRE, CALCULE_LE, 8, actifs(6, 2, 1));

        assertThat(segment.inscrits()).isEqualTo(8);
        assertThat(segment.retention()).containsExactly(
            new Retention(JalonRetention.J30, StatutRetention.MESUREE, LocalDateTime.of(2026, 10, 31, 0, 0), 6L, new BigDecimal("75.0")),
            new Retention(JalonRetention.J60, StatutRetention.MESUREE, LocalDateTime.of(2026, 11, 30, 0, 0), 2L, new BigDecimal("25.0")),
            new Retention(JalonRetention.J90, StatutRetention.EN_COURS, LocalDateTime.of(2026, 12, 30, 0, 0), null, null));
        assertThat(segment.retention(JalonRetention.J60).taux()).isEqualTo(new BigDecimal("25.0"));
    }

    @Test
    @DisplayName("aucun inscrit : sans inscrit aux jalons observables, en cours aux autres")
    void sansInscrit() {
        SegmentCohorte segment = SegmentCohorte.mesurer(SEPTEMBRE, CALCULE_LE, 0, actifs(0, 0, 0));

        assertThat(segment.retention()).extracting(Retention::statut).containsExactly(
            StatutRetention.SANS_INSCRIT, StatutRetention.SANS_INSCRIT, StatutRetention.EN_COURS);
    }

    @Test
    @DisplayName("un jalon manquant dans les actifs : refusé")
    void jalonManquant() {
        assertThatThrownBy(() -> SegmentCohorte.mesurer(SEPTEMBRE, CALCULE_LE, 8, Map.of(JalonRetention.J30, 1L)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("rétentions dans le désordre, en double ou manquantes : refusées")
    void ordreDesJalons() {
        Retention j30 = Retention.mesurer(JalonRetention.J30, SEPTEMBRE, CALCULE_LE, 8, 6);
        Retention j60 = Retention.mesurer(JalonRetention.J60, SEPTEMBRE, CALCULE_LE, 8, 2);
        Retention j90 = Retention.mesurer(JalonRetention.J90, SEPTEMBRE, CALCULE_LE, 8, 1);

        assertThat(new SegmentCohorte(8, List.of(j30, j60, j90)).retention()).containsExactly(j30, j60, j90);
        assertThatThrownBy(() -> new SegmentCohorte(8, List.of(j60, j30, j90))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SegmentCohorte(8, List.of(j30, j60))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SegmentCohorte(8, List.of(j30, j30, j90))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("mesure incohérente avec les inscrits : plus d'actifs que d'inscrits, taux faux, mesure sans inscrit, sans inscrit avec inscrits")
    void coherenceAvecLesInscrits() {
        Retention j60 = Retention.mesurer(JalonRetention.J60, SEPTEMBRE, CALCULE_LE, 8, 2);
        Retention j90 = Retention.mesurer(JalonRetention.J90, SEPTEMBRE, CALCULE_LE, 8, 1);
        LocalDateTime observable = JalonRetention.J30.observableLe(SEPTEMBRE);

        Retention neufActifs = new Retention(JalonRetention.J30, StatutRetention.MESUREE, observable, 9L, new BigDecimal("100.0"));
        assertThatThrownBy(() -> new SegmentCohorte(8, List.of(neufActifs, j60, j90))).isInstanceOf(IllegalArgumentException.class);

        Retention tauxFaux = new Retention(JalonRetention.J30, StatutRetention.MESUREE, observable, 6L, new BigDecimal("75.1"));
        assertThatThrownBy(() -> new SegmentCohorte(8, List.of(tauxFaux, j60, j90))).isInstanceOf(IllegalArgumentException.class);

        Retention mesureSansInscrit = new Retention(JalonRetention.J30, StatutRetention.MESUREE, observable, 0L, new BigDecimal("0.0"));
        Retention j60Vide = Retention.mesurer(JalonRetention.J60, SEPTEMBRE, CALCULE_LE, 0, 0);
        Retention j90Vide = Retention.mesurer(JalonRetention.J90, SEPTEMBRE, CALCULE_LE, 0, 0);
        assertThatThrownBy(() -> new SegmentCohorte(0, List.of(mesureSansInscrit, j60Vide, j90Vide)))
            .isInstanceOf(IllegalArgumentException.class);

        Retention sansInscrit = new Retention(JalonRetention.J30, StatutRetention.SANS_INSCRIT, observable, null, null);
        assertThatThrownBy(() -> new SegmentCohorte(8, List.of(sansInscrit, j60, j90))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("du mois : chaque rétention a la date d'observation de son jalon pour ce mois")
    void duMois() {
        Retention j30 = Retention.mesurer(JalonRetention.J30, SEPTEMBRE, CALCULE_LE, 8, 6);
        Retention j60 = Retention.mesurer(JalonRetention.J60, SEPTEMBRE, CALCULE_LE, 8, 2);
        Retention j90 = Retention.mesurer(JalonRetention.J90, SEPTEMBRE, CALCULE_LE, 8, 1);
        Retention j90AutreMois = Retention.mesurer(JalonRetention.J90, SEPTEMBRE.minusMonths(1), CALCULE_LE, 8, 1);

        assertThat(new SegmentCohorte(8, List.of(j30, j60, j90)).estDuMois(SEPTEMBRE)).isTrue();
        assertThat(new SegmentCohorte(8, List.of(j30, j60, j90)).estDuMois(SEPTEMBRE.plusMonths(1))).isFalse();
        assertThat(new SegmentCohorte(8, List.of(j30, j60, j90AutreMois)).estDuMois(SEPTEMBRE)).isFalse();
    }

    @Test
    @DisplayName("inscrits négatifs ou rétentions absentes : refusés")
    void absents() {
        assertThatThrownBy(() -> new SegmentCohorte(-1, List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SegmentCohorte(0, null)).isInstanceOf(NullPointerException.class);
    }
}
