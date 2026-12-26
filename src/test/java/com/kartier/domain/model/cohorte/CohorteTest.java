package com.kartier.domain.model.cohorte;

import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;

import static com.kartier.domain.model.cohorte.EffectifsCohorteTest.actifs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cohorte d'un mois d'inscription (#17) : clients, prestataires, et l'ensemble des deux. */
class CohorteTest {

    private static final YearMonth AOUT = YearMonth.of(2026, 8);
    /** Août 2026 : les trois jalons sont observables (J90 le 2026-11-30). */
    private static final LocalDateTime CALCULE_LE = LocalDateTime.of(2026, 12, 25, 10, 0);

    @Test
    @DisplayName("l'ensemble additionne inscrits et actifs des clients et des prestataires, puis calcule son propre taux")
    void ensemble() {
        Cohorte cohorte = Cohorte.mesurer(CALCULE_LE,
            new EffectifsCohorte(AOUT, UserRole.CLIENT, 10, actifs(4, 2, 1)),
            new EffectifsCohorte(AOUT, UserRole.PRESTATAIRE, 2, actifs(2, 1, 0)));

        assertThat(cohorte.mois()).isEqualTo(AOUT);
        assertThat(cohorte.clients().inscrits()).isEqualTo(10);
        assertThat(cohorte.prestataires().inscrits()).isEqualTo(2);
        assertThat(cohorte.ensemble().inscrits()).isEqualTo(12);
        assertThat(cohorte.ensemble().retention()).extracting(Retention::actifs).containsExactly(6L, 3L, 1L);
        // 6/12, 3/12, 1/12 = 8,33… : pas la moyenne des taux des segments (40 % et 100 % à J30).
        assertThat(cohorte.ensemble().retention()).extracting(Retention::taux)
            .containsExactly(new BigDecimal("50.0"), new BigDecimal("25.0"), new BigDecimal("8.3"));
        assertThat(cohorte.clients().retention()).extracting(Retention::taux)
            .containsExactly(new BigDecimal("40.0"), new BigDecimal("20.0"), new BigDecimal("10.0"));
        assertThat(cohorte.prestataires().retention()).extracting(Retention::taux)
            .containsExactly(new BigDecimal("100.0"), new BigDecimal("50.0"), new BigDecimal("0.0"));
    }

    @Test
    @DisplayName("un segment sans inscrit n'empêche pas la mesure des autres")
    void segmentVide() {
        Cohorte cohorte = Cohorte.mesurer(CALCULE_LE,
            new EffectifsCohorte(AOUT, UserRole.CLIENT, 4, actifs(1, 1, 1)),
            EffectifsCohorte.aucun(AOUT, UserRole.PRESTATAIRE));

        assertThat(cohorte.prestataires().retention()).extracting(Retention::statut).containsOnly(StatutRetention.SANS_INSCRIT);
        assertThat(cohorte.clients().retention()).extracting(Retention::statut).containsOnly(StatutRetention.MESUREE);
        assertThat(cohorte.ensemble().retention()).extracting(Retention::taux).containsOnly(new BigDecimal("25.0"));
    }

    @Test
    @DisplayName("rôles inversés ou mois différents : refusés")
    void incoherents() {
        EffectifsCohorte clients = new EffectifsCohorte(AOUT, UserRole.CLIENT, 1, actifs(0, 0, 0));
        EffectifsCohorte prestataires = new EffectifsCohorte(AOUT, UserRole.PRESTATAIRE, 1, actifs(0, 0, 0));

        assertThatThrownBy(() -> Cohorte.mesurer(CALCULE_LE, prestataires, clients)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Cohorte.mesurer(CALCULE_LE, clients, clients)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Cohorte.mesurer(CALCULE_LE, clients,
            new EffectifsCohorte(AOUT.plusMonths(1), UserRole.PRESTATAIRE, 1, actifs(0, 0, 0))))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("ensemble dont les inscrits ne sont pas la somme des segments, ou segment d'un autre mois : refusés")
    void invariants() {
        SegmentCohorte deux = SegmentCohorte.mesurer(AOUT, CALCULE_LE, 2, actifs(1, 1, 1));
        SegmentCohorte un = SegmentCohorte.mesurer(AOUT, CALCULE_LE, 1, actifs(1, 1, 1));
        SegmentCohorte unDeJuillet = SegmentCohorte.mesurer(AOUT.minusMonths(1), CALCULE_LE, 1, actifs(1, 1, 1));

        assertThat(new Cohorte(AOUT, deux, un, un).ensemble()).isEqualTo(deux);
        assertThatThrownBy(() -> new Cohorte(AOUT, un, un, un)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Cohorte(AOUT, deux, unDeJuillet, un)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Cohorte(null, deux, un, un)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Cohorte(AOUT, null, un, un)).isInstanceOf(NullPointerException.class);
    }
}
