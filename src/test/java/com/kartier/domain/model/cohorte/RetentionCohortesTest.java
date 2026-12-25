package com.kartier.domain.model.cohorte;

import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import static com.kartier.domain.model.cohorte.EffectifsCohorteTest.actifs;
import static com.kartier.domain.model.cohorte.StatutRetention.EN_COURS;
import static com.kartier.domain.model.cohorte.StatutRetention.MESUREE;
import static com.kartier.domain.model.cohorte.StatutRetention.SANS_INSCRIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rétention des cohortes d'une plage de mois (#17) : une cohorte par mois, du plus ancien au plus récent, même sans
 * inscrit ; chaque jalon mesuré seulement s'il est observable pour tout le mois à l'instant du calcul.
 */
class RetentionCohortesTest {

    /** Observables à cet instant : J30 jusqu'à octobre (2026-12-01), J60 jusqu'à septembre (2026-11-30), J90 jusqu'à août. */
    private static final LocalDateTime CALCULE_LE = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_000);
    private static final LocalDateTime VALABLE = CALCULE_LE.plusHours(1);
    private static final PlageCohortes AOUT_A_DECEMBRE = new PlageCohortes(YearMonth.of(2026, 8), YearMonth.of(2026, 12));

    @Test
    @DisplayName("jeu cohérent sur cinq mois : jalons mesurés ou en cours selon le mois, mois sans inscrit présents")
    void cinqMois() {
        RetentionCohortes retention = RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, VALABLE, List.of(
            new EffectifsCohorte(YearMonth.of(2026, 8), UserRole.CLIENT, 10, actifs(5, 3, 2)),
            new EffectifsCohorte(YearMonth.of(2026, 8), UserRole.PRESTATAIRE, 2, actifs(2, 1, 1)),
            new EffectifsCohorte(YearMonth.of(2026, 9), UserRole.CLIENT, 4, actifs(1, 1, 1)),
            new EffectifsCohorte(YearMonth.of(2026, 10), UserRole.PRESTATAIRE, 3, actifs(3, 2, 0)),
            new EffectifsCohorte(YearMonth.of(2026, 12), UserRole.CLIENT, 7, actifs(7, 0, 0))));

        assertThat(retention.plage()).isEqualTo(AOUT_A_DECEMBRE);
        assertThat(retention.calculeLe()).isEqualTo(CALCULE_LE);
        assertThat(retention.valableJusqua()).isEqualTo(VALABLE);
        assertThat(retention.cohortes()).extracting(Cohorte::mois).containsExactly(YearMonth.of(2026, 8), YearMonth.of(2026, 9),
            YearMonth.of(2026, 10), YearMonth.of(2026, 11), YearMonth.of(2026, 12));

        Cohorte aout = retention.cohortes().get(0);
        assertThat(aout.ensemble().inscrits()).isEqualTo(12);
        assertThat(aout.ensemble().retention()).extracting(Retention::statut).containsExactly(MESUREE, MESUREE, MESUREE);
        assertThat(aout.ensemble().retention()).extracting(Retention::taux)
            .containsExactly(new BigDecimal("58.3"), new BigDecimal("33.3"), new BigDecimal("25.0"));

        Cohorte septembre = retention.cohortes().get(1);
        assertThat(septembre.clients().retention()).extracting(Retention::statut).containsExactly(MESUREE, MESUREE, EN_COURS);
        assertThat(septembre.prestataires().inscrits()).isZero();
        assertThat(septembre.prestataires().retention()).extracting(Retention::statut).containsExactly(SANS_INSCRIT, SANS_INSCRIT, EN_COURS);

        Cohorte octobre = retention.cohortes().get(2);
        assertThat(octobre.prestataires().retention()).extracting(Retention::statut).containsExactly(MESUREE, EN_COURS, EN_COURS);
        assertThat(octobre.prestataires().retention().get(0).taux()).isEqualTo(new BigDecimal("100.0"));
        // Les actifs relevés pour un jalon en cours ne sont jamais publiés.
        assertThat(octobre.prestataires().retention().get(1).actifs()).isNull();

        Cohorte novembre = retention.cohortes().get(3);
        assertThat(novembre.ensemble().inscrits()).isZero();
        assertThat(novembre.ensemble().retention()).extracting(Retention::statut).containsOnly(EN_COURS);

        Cohorte decembre = retention.cohortes().get(4);
        assertThat(decembre.clients().inscrits()).isEqualTo(7);
        assertThat(decembre.ensemble().retention()).extracting(Retention::statut).containsOnly(EN_COURS);
        assertThat(decembre.ensemble().retention()).extracting(Retention::observableLe).containsExactly(
            LocalDateTime.of(2027, 1, 31, 0, 0), LocalDateTime.of(2027, 3, 2, 0, 0), LocalDateTime.of(2027, 4, 1, 0, 0));
    }

    @Test
    @DisplayName("aucun effectif relevé : une cohorte vide par mois")
    void aucunEffectif() {
        RetentionCohortes retention = RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, VALABLE, List.of());

        assertThat(retention.cohortes()).hasSize(5);
        assertThat(retention.cohortes()).allSatisfy(cohorte -> assertThat(cohorte.ensemble().inscrits()).isZero());
    }

    @Test
    @DisplayName("effectifs hors de la plage, ou deux fois le même mois et le même rôle : refusés (relevé incohérent)")
    void releveIncoherent() {
        EffectifsCohorte juillet = new EffectifsCohorte(YearMonth.of(2026, 7), UserRole.CLIENT, 1, actifs(0, 0, 0));
        EffectifsCohorte janvier = new EffectifsCohorte(YearMonth.of(2027, 1), UserRole.CLIENT, 1, actifs(0, 0, 0));
        EffectifsCohorte aout = new EffectifsCohorte(YearMonth.of(2026, 8), UserRole.CLIENT, 1, actifs(0, 0, 0));

        assertThatThrownBy(() -> RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, VALABLE, List.of(juillet)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE.plusMonths(1), VALABLE.plusMonths(1), List.of(janvier)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, VALABLE, List.of(aout, aout)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("plage qui finit après le mois du calcul : refusée")
    void plageApresLeCalcul() {
        assertThatThrownBy(() -> RetentionCohortes.calculer(AOUT_A_DECEMBRE, LocalDateTime.of(2026, 11, 30, 23, 59), LocalDateTime.of(2026, 12, 1, 0, 59), List.of()))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(RetentionCohortes.calculer(AOUT_A_DECEMBRE, LocalDateTime.of(2026, 12, 1, 0, 0), LocalDateTime.of(2026, 12, 1, 1, 0), List.of()).cohortes()).hasSize(5);
    }

    @Test
    @DisplayName("cohortes qui ne sont pas exactement les mois de la plage, dans l'ordre : refusées")
    void cohortesDeLaPlage() {
        List<Cohorte> cohortes = RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, VALABLE, List.of()).cohortes();

        assertThatThrownBy(() -> new RetentionCohortes(AOUT_A_DECEMBRE, CALCULE_LE, VALABLE, cohortes.subList(0, 4)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetentionCohortes(AOUT_A_DECEMBRE, CALCULE_LE, VALABLE,
            List.of(cohortes.get(1), cohortes.get(0), cohortes.get(2), cohortes.get(3), cohortes.get(4))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetentionCohortes(null, CALCULE_LE, VALABLE, cohortes)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new RetentionCohortes(AOUT_A_DECEMBRE, null, VALABLE, cohortes)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, VALABLE, null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("validité qui ne suit pas le calcul, ou absente : refusée")
    void validite() {
        assertThatThrownBy(() -> RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, CALCULE_LE, List.of()))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, CALCULE_LE.minusNanos(1_000), List.of()))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, null, List.of()))
            .isInstanceOf(NullPointerException.class);
        assertThat(RetentionCohortes.calculer(AOUT_A_DECEMBRE, CALCULE_LE, CALCULE_LE.plusNanos(1_000), List.of()).valableJusqua())
            .isEqualTo(CALCULE_LE.plusNanos(1_000));
    }

    @Test
    @DisplayName("cohorte mesurée à un autre instant que le calcul : refusée")
    void memeInstant() {
        PlageCohortes aoutAOctobre = new PlageCohortes(YearMonth.of(2026, 8), YearMonth.of(2026, 10));
        List<EffectifsCohorte> effectifs = List.of(new EffectifsCohorte(YearMonth.of(2026, 10), UserRole.CLIENT, 1, actifs(1, 0, 0)));
        List<Cohorte> auCalcul = RetentionCohortes.calculer(aoutAOctobre, CALCULE_LE, VALABLE, effectifs).cohortes();
        List<Cohorte> unMoisAvant = RetentionCohortes.calculer(aoutAOctobre, CALCULE_LE.minusDays(30), VALABLE.minusDays(30), effectifs).cohortes();

        // Octobre : J30 observable le 2026-12-01, donc en cours le 2026-11-25 et mesuré le 2026-12-25.
        assertThat(new RetentionCohortes(aoutAOctobre, CALCULE_LE, VALABLE, auCalcul).cohortes()).isEqualTo(auCalcul);
        assertThatThrownBy(() -> new RetentionCohortes(aoutAOctobre, CALCULE_LE, VALABLE, unMoisAvant))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetentionCohortes(aoutAOctobre, CALCULE_LE.minusDays(30), VALABLE.minusDays(30), auCalcul))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
