package com.kartier.application.fake;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Horloge réglable pour les tests : elle reste à l'heure qu'on lui donne, et ne bouge que par {@link #regler}.
 * Fuseau UTC : {@code LocalDateTime.now(horloge)} rend exactement l'heure réglée.
 */
public class HorlogeDeTest extends Clock {

    private Instant instant;

    public HorlogeDeTest(LocalDateTime heure) {
        regler(heure);
    }

    public void regler(LocalDateTime heure) {
        this.instant = heure.toInstant(ZoneOffset.UTC);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("Horloge de test : fuseau UTC uniquement");
    }

    @Override
    public Instant instant() {
        return instant;
    }
}
