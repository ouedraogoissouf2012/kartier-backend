package com.kartier.domain.model.statistiques;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Fenêtre de réception des demandes comptées (#27) : sa fin est l'instant du calcul, son début découle de la période. */
class FenetreStatistiquesTest {

    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 26, 10, 0, 0, 123_456_000);

    @Test
    @DisplayName("fenêtre glissante : début = fin − durée de la période, les deux bornes incluses")
    void glissante() {
        FenetreStatistiques fenetre = FenetreStatistiques.finissantA(PeriodeStatistiques.TRENTE_JOURS, FIN);

        assertThat(fenetre.periode()).isSameAs(PeriodeStatistiques.TRENTE_JOURS);
        assertThat(fenetre.debut()).isEqualTo(FIN.minusDays(30));
        assertThat(fenetre.fin()).isEqualTo(FIN);
    }

    @Test
    @DisplayName("tout : pas de début, la fin reste l'instant du calcul")
    void tout() {
        FenetreStatistiques fenetre = FenetreStatistiques.finissantA(PeriodeStatistiques.TOUT, FIN);

        assertThat(fenetre.periode()).isSameAs(PeriodeStatistiques.TOUT);
        assertThat(fenetre.debut()).isNull();
        assertThat(fenetre.fin()).isEqualTo(FIN);
    }

    @Test
    @DisplayName("un début qui ne découle pas de la période et de la fin est refusé")
    void debutIncoherent() {
        assertThatThrownBy(() -> new FenetreStatistiques(PeriodeStatistiques.SEPT_JOURS, FIN.minusDays(30), FIN))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FenetreStatistiques(PeriodeStatistiques.SEPT_JOURS, null, FIN))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FenetreStatistiques(PeriodeStatistiques.TOUT, FIN.minusDays(7), FIN))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("période ou fin absente : refusée")
    void absents() {
        assertThatThrownBy(() -> FenetreStatistiques.finissantA(null, FIN)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> FenetreStatistiques.finissantA(PeriodeStatistiques.TOUT, null))
            .isInstanceOf(NullPointerException.class);
    }
}
