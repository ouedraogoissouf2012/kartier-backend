package com.kartier.application.service;

import com.kartier.application.fake.InMemoryPositionSuiviStore;
import com.kartier.domain.model.PositionSuivi;
import com.kartier.domain.vo.GeoLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purge des positions de suivi expirées (#11), déterministe : la limite vient de l'horloge injectée, jamais de
 * l'heure réelle d'exécution.
 */
class PurgerPositionsExpireesServiceTest {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 18, 0);

    @Test
    @DisplayName("efface les positions reçues il y a 4 h ou plus, garde les plus récentes, et dit combien")
    void purge() {
        InMemoryPositionSuiviStore positions = new InMemoryPositionSuiviStore();
        PositionSuivi recente = position(MAINTENANT.minusHours(4).plusNanos(1_000));
        positions.existe(position(MAINTENANT.minusHours(4)));
        positions.existe(position(MAINTENANT.minusDays(2)));
        positions.existe(recente);
        PurgerPositionsExpireesService service = new PurgerPositionsExpireesService(positions,
            Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));

        int effacees = service.execute();

        assertThat(effacees).isEqualTo(2);
        assertThat(positions.purges()).containsExactly(MAINTENANT.minusHours(4));
        assertThat(positions.toutes()).containsExactly(recente);
    }

    @Test
    @DisplayName("rien à purger : 0")
    void rienAPurger() {
        InMemoryPositionSuiviStore positions = new InMemoryPositionSuiviStore();
        PurgerPositionsExpireesService service = new PurgerPositionsExpireesService(positions,
            Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));

        assertThat(service.execute()).isZero();
    }

    private static PositionSuivi position(LocalDateTime recueLe) {
        return new PositionSuivi(UUID.randomUUID(), new GeoLocation(5.3364, -4.0267), recueLe);
    }
}
