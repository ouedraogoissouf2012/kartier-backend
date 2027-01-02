package com.kartier.domain.model.certification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Les critères du badge sont définis une seule fois, et chacun est présentable au prestataire (#38). */
class CritereCertificationTest {

    @ParameterizedTest
    @EnumSource(CritereCertification.class)
    @DisplayName("chaque critère a un libellé non vide, affichable tel quel")
    void chaqueCritereAUnLibelle(CritereCertification critere) {
        assertThat(critere.libelle()).isNotBlank();
    }

    @Test
    @DisplayName("les libellés citent le seuil qu'ils exigent : un seuil modifié ne laisse pas un texte périmé")
    void lesLibellesCitentLeurSeuil() {
        assertThat(CritereCertification.ANCIENNETE.libelle())
            .contains(String.valueOf(CritereCertification.ANCIENNETE_MINIMALE.toDays()));
        assertThat(CritereCertification.EVALUATIONS.libelle())
            .contains(String.valueOf(CritereCertification.EVALUATIONS_MINIMALES));
        assertThat(CritereCertification.NOTE_MOYENNE.libelle())
            .contains(String.valueOf(CritereCertification.NOTE_MOYENNE_MINIMALE));
    }

    @Test
    @DisplayName("les seuils sont ceux décidés pour le badge (ADR 0017) : un changement est un choix, pas un effet de bord")
    void seuilsDecides() {
        assertThat(CritereCertification.ANCIENNETE_MINIMALE.toDays()).isEqualTo(90);
        assertThat(CritereCertification.EVALUATIONS_MINIMALES).isEqualTo(10);
        assertThat(CritereCertification.NOTE_MOYENNE_MINIMALE).isEqualTo(4);
    }
}
