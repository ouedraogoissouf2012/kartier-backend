package com.kartier.domain.model.sequestre;

import com.kartier.domain.model.litige.Repartition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cycle de vie d'un séquestre (#5) : la table complète des 36 couples (départ, cible). Ce qui n'y figure pas est
 * interdit, et les trois statuts réglés sont définitifs.
 */
class StatutSequestreTest {

    private static final Map<StatutSequestre, Set<StatutSequestre>> TRANSITIONS = Map.of(
        StatutSequestre.PENDING, EnumSet.of(StatutSequestre.HELD, StatutSequestre.CANCELLED),
        // Paiement arrivé après l'annulation de la demande : reçu, et aussitôt à rembourser.
        StatutSequestre.CANCELLED, EnumSet.of(StatutSequestre.REFUNDED),
        StatutSequestre.HELD, EnumSet.of(StatutSequestre.RELEASED, StatutSequestre.REFUNDED, StatutSequestre.SPLIT),
        StatutSequestre.RELEASED, EnumSet.noneOf(StatutSequestre.class),
        StatutSequestre.REFUNDED, EnumSet.noneOf(StatutSequestre.class),
        StatutSequestre.SPLIT, EnumSet.noneOf(StatutSequestre.class));

    @ParameterizedTest(name = "depuis {0}")
    @EnumSource(StatutSequestre.class)
    @DisplayName("transitions possibles depuis chaque statut, et aucune autre")
    void transitions(StatutSequestre depart) {
        assertThat(TRANSITIONS).containsKey(depart);
        for (StatutSequestre cible : StatutSequestre.values()) {
            assertThat(depart.suivantsPossibles().contains(cible))
                .as("%s → %s", depart, cible)
                .isEqualTo(TRANSITIONS.get(depart).contains(cible));
        }
    }

    @Test
    @DisplayName("les fonds sont réglés (attribués, règlement à transmettre) en RELEASED, REFUNDED et SPLIT seulement")
    void regle() {
        assertThat(EnumSet.allOf(StatutSequestre.class).stream().filter(StatutSequestre::estRegle))
            .containsExactlyInAnyOrder(StatutSequestre.RELEASED, StatutSequestre.REFUNDED, StatutSequestre.SPLIT);
    }

    @Test
    @DisplayName("le statut d'un règlement découle des montants réellement attribués, pas du libellé de la décision")
    void pourUneRepartition() {
        assertThat(StatutSequestre.pour(new Repartition(25_000, 0))).isEqualTo(StatutSequestre.RELEASED);
        assertThat(StatutSequestre.pour(new Repartition(0, 25_000))).isEqualTo(StatutSequestre.REFUNDED);
        assertThat(StatutSequestre.pour(new Repartition(1, 24_999))).isEqualTo(StatutSequestre.SPLIT);
        assertThat(StatutSequestre.pour(new Repartition(24_999, 1))).isEqualTo(StatutSequestre.SPLIT);
        assertThatThrownBy(() -> StatutSequestre.pour(new Repartition(0, 0)))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
