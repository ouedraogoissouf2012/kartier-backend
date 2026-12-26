package com.kartier.domain.model.statistiques;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.kartier.domain.model.StatutDemande.TERMINEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Ligne du relevé des demandes reçues par un prestataire (#27) : un statut, un nombre de demandes, un montant. */
class DemandesParStatutTest {

    @Test
    @DisplayName("ligne valide : conservée telle quelle")
    void valide() {
        DemandesParStatut ligne = new DemandesParStatut(TERMINEE, 3, 45_000);

        assertThat(ligne.statut()).isSameAs(TERMINEE);
        assertThat(ligne.demandes()).isEqualTo(3);
        assertThat(ligne.montantDevisAcceptesXof()).isEqualTo(45_000);
    }

    @Test
    @DisplayName("zéro demande et zéro franc : admis")
    void zero() {
        assertThat(new DemandesParStatut(TERMINEE, 0, 0).demandes()).isZero();
    }

    @Test
    @DisplayName("statut absent, nombre ou montant négatif : refusés")
    void invalides() {
        assertThatThrownBy(() -> new DemandesParStatut(null, 1, 0)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DemandesParStatut(TERMINEE, -1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DemandesParStatut(TERMINEE, 1, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
