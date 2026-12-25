package com.kartier.application.service;

import com.kartier.application.fake.InMemorySequestreStore;
import com.kartier.application.fake.InMemorySequestreStore.Selection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Ordres de règlement à transmettre au prestataire de paiement (#5) : lot borné, dans l'ordre du port. */
class ListerReglementsATransmettreServiceTest {

    @Test
    @DisplayName("lot de 200 au plus, le plus anciennement réglé d'abord (ordre du port)")
    void lot() {
        InMemorySequestreStore sequestres = new InMemorySequestreStore();
        List<UUID> enAttente = Stream.generate(UUID::randomUUID).limit(201).toList();
        sequestres.reglementsATransmettre(enAttente);

        List<UUID> lot = new ListerReglementsATransmettreService(sequestres).execute();

        assertThat(lot).containsExactlyElementsOf(enAttente.subList(0, 200));
        assertThat(sequestres.selections()).containsExactly(new Selection(null, 200));
        assertThat(ListerReglementsATransmettreService.TAILLE_DU_LOT).isEqualTo(200);
    }
}
