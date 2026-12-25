package com.kartier.bootstrap.planification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Déclencheur planifié de la purge des positions expirées (#11). Son enregistrement dans l'application réelle est
 * vérifié par {@code SuiviPositionParcoursIT}.
 */
class PurgePositionsSuiviTest {

    @Test
    @DisplayName("chaque passage lance la purge une fois")
    void lanceLaPurge() {
        AtomicInteger appels = new AtomicInteger();
        PurgePositionsSuivi planification = new PurgePositionsSuivi(() -> {
            appels.incrementAndGet();
            return 3;
        });

        planification.purger();
        planification.purger();

        assertThat(appels).hasValue(2);
    }

    @Test
    @DisplayName("intervalle et délai initial viennent de la configuration (kartier.suivi.purge.*), sans valeur codée en dur")
    void configurable() throws NoSuchMethodException {
        Scheduled planifie = PurgePositionsSuivi.class.getMethod("purger").getAnnotation(Scheduled.class);

        assertThat(planifie).isNotNull();
        assertThat(planifie.fixedDelayString()).isEqualTo("${kartier.suivi.purge.intervalle}");
        assertThat(planifie.initialDelayString()).isEqualTo("${kartier.suivi.purge.delai-initial}");
    }
}
