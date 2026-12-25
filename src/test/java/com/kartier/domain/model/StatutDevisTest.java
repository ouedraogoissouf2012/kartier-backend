package com.kartier.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class StatutDevisTest {

    /** Doit rester aligné sur l'index unique partiel {@code ux_devis_actif_par_demande} (V13). */
    @ParameterizedTest(name = "{0} actif : {1}")
    @CsvSource({"PROPOSE, true", "ACCEPTE, true", "REFUSE, false", "REMPLACE, false"})
    @DisplayName("seuls un devis en attente et un devis accepté occupent la demande")
    void estActif(StatutDevis statut, boolean actif) {
        assertThat(statut.estActif()).isEqualTo(actif);
    }
}
