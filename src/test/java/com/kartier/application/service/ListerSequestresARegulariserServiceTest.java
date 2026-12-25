package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemorySequestreStore;
import com.kartier.application.fake.InMemorySequestreStore.Selection;
import com.kartier.domain.model.litige.Litige;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Présélection de la tâche planifiée (#5) : la limite de clôture vient de l'horloge injectée et du délai de signalement
 * des litiges (#9), le lot est borné.
 */
class ListerSequestresARegulariserServiceTest {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 3, 0);

    private final InMemorySequestreStore sequestres = new InMemorySequestreStore();
    private final HorlogeDeTest horloge = new HorlogeDeTest(MAINTENANT);

    @Test
    @DisplayName("demandes terminées au plus tard il y a 7 jours (délai de signalement), lot de 200 au plus, dans l'ordre du port")
    void selection() {
        List<UUID> candidats = Stream.generate(UUID::randomUUID).limit(250).toList();
        sequestres.aRegulariser(candidats);

        List<UUID> lot = new ListerSequestresARegulariserService(sequestres, horloge).execute();

        assertThat(lot).containsExactlyElementsOf(candidats.subList(0, 200));
        assertThat(sequestres.selections()).containsExactly(
            new Selection(MAINTENANT.minus(Litige.DELAI_DE_SIGNALEMENT), ListerSequestresARegulariserService.TAILLE_DU_LOT));
        assertThat(ListerSequestresARegulariserService.TAILLE_DU_LOT).isEqualTo(200);
    }

    @Test
    @DisplayName("la limite suit l'horloge : un passage plus tard regarde plus loin")
    void suitLHorloge() {
        ListerSequestresARegulariserService service = new ListerSequestresARegulariserService(sequestres, horloge);

        service.execute();
        horloge.regler(MAINTENANT.plusHours(1));
        service.execute();

        assertThat(sequestres.selections()).extracting(Selection::clotureAuPlusTard)
            .containsExactly(MAINTENANT.minusDays(7), MAINTENANT.minusDays(7).plusHours(1));
    }
}
