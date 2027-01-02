package com.kartier.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Horloge réelle avancée d'un décalage réglable, pour les tests de l'application complète : les dates écrites par
 * Hibernate (heure réelle de la JVM) restent cohérentes avec l'horloge des use cases, et un test peut « faire passer »
 * une heure sans l'attendre ({@link #avancer}). Fuseau par défaut de la JVM, comme {@code HorlogeConfig}.
 */
public class HorlogeDecalable extends Clock {

    private volatile Duration decalage = Duration.ZERO;

    /** Avance l'horloge de {@code duree} (cumulatif). */
    public void avancer(Duration duree) {
        Objects.requireNonNull(duree, "duree");
        decalage = decalage.plus(duree);
    }

    /**
     * Remet l'horloge à l'heure réelle. À appeler avant chaque test : cette horloge est un <b>bean</b>, donc partagée
     * par toutes les méthodes d'une classe, et le décalage laissé par l'une fausse les suivantes — une donnée créée à
     * l'heure réelle y paraîtrait déjà vieille de plusieurs heures (constaté au #39).
     */
    public void reinitialiser() {
        decalage = Duration.ZERO;
    }

    @Override
    public ZoneId getZone() {
        return ZoneId.systemDefault();
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("Horloge de test : fuseau par défaut de la JVM uniquement");
    }

    @Override
    public Instant instant() {
        return Instant.now().plus(decalage);
    }
}
