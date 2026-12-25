package com.kartier.domain.model.surge;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Surge d'un quartier (#14) : la tension mesurée sur la fenêtre, et la majoration que la grille en déduit. */
class SurgePricingTest {

    private static final UUID QUARTIER = UUID.fromString("40000000-0000-0000-0000-000000000001");
    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 25, 10, 0);
    private static final LocalDateTime DEBUT = FIN.minus(TensionQuartier.FENETRE);

    @Test
    @DisplayName("fenêtre glissante de 24 heures")
    void fenetre() {
        assertThat(TensionQuartier.FENETRE).isEqualTo(Duration.ofHours(24));
    }

    @Test
    @DisplayName("la majoration est celle de la grille pour les demandes et prestataires mesurés ; le reste est repris tel quel")
    void calcul() {
        TensionQuartier tension = new TensionQuartier(QUARTIER, "Angré", "Abidjan", 9, 2);

        SurgePricing surge = SurgePricing.calculer(tension, DEBUT, FIN, GrilleSurge.REFERENCE);

        assertThat(surge.tension()).isEqualTo(tension);
        assertThat(surge.fenetreDebut()).isEqualTo(DEBUT);
        assertThat(surge.fenetreFin()).isEqualTo(FIN);
        assertThat(surge.grille()).isEqualTo(GrilleSurge.REFERENCE);
        assertThat(surge.majoration()).isEqualTo(new MajorationSurge(new BigDecimal("4.50"), 1, new BigDecimal("1.25"), false));
    }

    @Test
    @DisplayName("fenêtre vide ou inversée, ou valeur absente : refusée")
    void invariants() {
        TensionQuartier tension = new TensionQuartier(QUARTIER, "Angré", "Abidjan", 0, 0);

        assertThatThrownBy(() -> SurgePricing.calculer(tension, FIN, FIN, GrilleSurge.REFERENCE))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SurgePricing.calculer(tension, FIN, DEBUT, GrilleSurge.REFERENCE))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SurgePricing.calculer(null, DEBUT, FIN, GrilleSurge.REFERENCE))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> SurgePricing.calculer(tension, null, FIN, GrilleSurge.REFERENCE))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> SurgePricing.calculer(tension, DEBUT, null, GrilleSurge.REFERENCE))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> SurgePricing.calculer(tension, DEBUT, FIN, null))
            .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("tension : comptes négatifs ou quartier absent refusés")
    void tensionInvalide() {
        assertThatThrownBy(() -> new TensionQuartier(QUARTIER, "Angré", "Abidjan", -1, 0))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TensionQuartier(QUARTIER, "Angré", "Abidjan", 0, -1))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TensionQuartier(null, "Angré", "Abidjan", 0, 0))
            .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("majoration : multiplicateur sous ×1,00, palier ou ratio négatif refusés")
    void majorationInvalide() {
        assertThatThrownBy(() -> new MajorationSurge(BigDecimal.ZERO, 0, new BigDecimal("0.99"), false))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MajorationSurge(BigDecimal.ZERO, -1, BigDecimal.ONE, false))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MajorationSurge(new BigDecimal("-0.01"), 0, BigDecimal.ONE, false))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
