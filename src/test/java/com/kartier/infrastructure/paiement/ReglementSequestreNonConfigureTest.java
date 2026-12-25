package com.kartier.infrastructure.paiement;

import com.kartier.application.port.out.ReglementSequestrePort;
import com.kartier.domain.model.sequestre.OrdreReglement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Sans prestataire de paiement (#4) : rien n'est jamais transmis, et la raison le dit. */
class ReglementSequestreNonConfigureTest {

    @Test
    @DisplayName("tout ordre reste à transmettre : réponse « indisponible », jamais « transmis »")
    void indisponible() {
        OrdreReglement ordre = new OrdreReglement(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 25_000,
            UUID.randomUUID(), 0, "FLW-ENC-1");

        assertThat(new ReglementSequestreNonConfigure().transmettre(ordre))
            .isEqualTo(new ReglementSequestrePort.Indisponible("aucun prestataire de paiement n'est configuré (#4)"));
    }
}
