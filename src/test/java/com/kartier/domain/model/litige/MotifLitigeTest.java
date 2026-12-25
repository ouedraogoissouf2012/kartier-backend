package com.kartier.domain.model.litige;

import com.kartier.domain.model.ParticipantDemande;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** Motifs d'un litige (#9) : chacun n'a de sens que pour la partie qui peut s'en plaindre. */
class MotifLitigeTest {

    @ParameterizedTest(name = "{0} : client {1}, prestataire {2}")
    @CsvSource({
        "PRESTATION_NON_REALISEE, true,  false",
        "PRESTATION_NON_CONFORME, true,  false",
        "NON_PAIEMENT,            false, true",
        "RETARD_OU_ABSENCE,       true,  true",
        "DESACCORD_SUR_LE_PRIX,   true,  true",
        "COMPORTEMENT,            true,  true",
        "AUTRE,                   true,  true",
    })
    @DisplayName("qui peut invoquer chaque motif")
    void ouvrablePar(MotifLitige motif, boolean client, boolean prestataire) {
        assertThat(motif.ouvrablePar(ParticipantDemande.CLIENT)).isEqualTo(client);
        assertThat(motif.ouvrablePar(ParticipantDemande.PRESTATAIRE)).isEqualTo(prestataire);
        assertThat(motif.ouvrablePar(null)).isFalse();
    }

    @Test
    @DisplayName("le tableau ci-dessus couvre tous les motifs, et chacun a un libellé lisible")
    void tousCouverts() {
        assertThat(MotifLitige.values()).hasSize(7);
        Arrays.stream(MotifLitige.values()).forEach(motif -> assertThat(motif.libelle()).isNotBlank());
        assertThat(MotifLitige.NON_PAIEMENT.libelle()).isEqualTo("non-paiement");
    }
}
