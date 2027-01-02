package com.kartier.domain.model.certification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** États du badge (#38) : demandé → en revue → certifié / refusé, et l'état initial qui n'est jamais enregistré. */
class StatutCertificationTest {

    @ParameterizedTest
    @EnumSource(StatutCertification.class)
    @DisplayName("chaque statut a un libellé non vide, affichable dans un message au prestataire")
    void chaqueStatutAUnLibelle(StatutCertification statut) {
        assertThat(statut.libelle()).isNotBlank();
    }

    @Test
    @DisplayName("une demande ne part que de l'absence de demande ou d'un refus")
    void statutsQuiPermettentUneDemande() {
        assertThat(StatutCertification.NON_DEMANDEE.permetDemande()).isTrue();
        assertThat(StatutCertification.REFUSEE.permetDemande()).isTrue();
        assertThat(StatutCertification.DEMANDEE.permetDemande()).isFalse();
        assertThat(StatutCertification.EN_REVUE.permetDemande()).isFalse();
        assertThat(StatutCertification.CERTIFIEE.permetDemande()).isFalse();
    }

    @Test
    @DisplayName("un administrateur ne prononce que « certifié » ou « refusé »")
    void statutsQuiSontUneDecision() {
        assertThat(StatutCertification.CERTIFIEE.estUneDecision()).isTrue();
        assertThat(StatutCertification.REFUSEE.estUneDecision()).isTrue();
        assertThat(StatutCertification.NON_DEMANDEE.estUneDecision()).isFalse();
        assertThat(StatutCertification.DEMANDEE.estUneDecision()).isFalse();
        assertThat(StatutCertification.EN_REVUE.estUneDecision()).isFalse();
    }

    @Test
    @DisplayName("un dossier en attente de l'administration est celui qui est demandé ou en revue")
    void statutsEnAttenteDAdministration() {
        assertThat(StatutCertification.DEMANDEE.attendUneDecision()).isTrue();
        assertThat(StatutCertification.EN_REVUE.attendUneDecision()).isTrue();
        assertThat(StatutCertification.NON_DEMANDEE.attendUneDecision()).isFalse();
        assertThat(StatutCertification.CERTIFIEE.attendUneDecision()).isFalse();
        assertThat(StatutCertification.REFUSEE.attendUneDecision()).isFalse();
    }

    @Test
    @DisplayName("seul NON_DEMANDEE n'est jamais enregistré : c'est l'absence de ligne")
    void seulNonDemandeeEstAbsent() {
        assertThat(StatutCertification.NON_DEMANDEE.estEnregistre()).isFalse();
        for (StatutCertification statut : StatutCertification.values()) {
            if (statut != StatutCertification.NON_DEMANDEE) {
                assertThat(statut.estEnregistre()).as("%s", statut).isTrue();
            }
        }
    }

    @Test
    @DisplayName("le badge n'est porté que par un dossier certifié")
    void seulCertifiePorteLeBadge() {
        for (StatutCertification statut : StatutCertification.values()) {
            assertThat(statut.porteLeBadge()).as("%s", statut).isEqualTo(statut == StatutCertification.CERTIFIEE);
        }
    }
}
