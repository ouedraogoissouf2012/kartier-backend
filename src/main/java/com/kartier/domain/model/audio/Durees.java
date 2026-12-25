package com.kartier.domain.model.audio;

import java.time.Duration;

/** Conversions exactes entre un nombre d'unités de temps (échantillons, unités d'une échelle) et une durée. */
final class Durees {

    /** Valeur d'un compteur qui a débordé : la durée correspondante est immense, jamais négative ni tronquée. */
    static final long SATURE = Long.MAX_VALUE;

    private Durees() {
    }

    /**
     * {@code unites / parSeconde} secondes, à la nanoseconde inférieure. Sans débordement : le reste de la division,
     * inférieur à {@code parSeconde} (au plus 2^32), multiplié par 10^9 tient sur 63 bits.
     *
     * @throws AudioIllisible si {@code parSeconde} est nul (échelle de temps absente)
     */
    static Duration de(long unites, long parSeconde) {
        if (parSeconde <= 0) {
            throw new AudioIllisible("échelle de temps nulle");
        }
        long positives = unites < 0 ? SATURE : unites;
        return Duration.ofSeconds(positives / parSeconde, (positives % parSeconde) * 1_000_000_000L / parSeconde);
    }

    /** {@code a + b}, ou {@link #SATURE} au-delà de {@code Long.MAX_VALUE} ; les deux sont positifs ou nuls. */
    static long somme(long a, long b) {
        long somme = a + b;
        return somme < 0 ? SATURE : somme;
    }

    /** {@code a × b}, ou {@link #SATURE} au-delà de {@code Long.MAX_VALUE} ; les deux sont positifs ou nuls. */
    static long produit(long a, long b) {
        if (a != 0 && b > SATURE / a) {
            return SATURE;
        }
        return a * b;
    }

    /**
     * Arrondi à la milliseconde supérieure : une durée enregistrée ne sous-estime jamais la durée mesurée. Au-delà d'un
     * siècle (où {@code toNanos} déborderait), la durée est rendue telle quelle.
     */
    static Duration alaMillisecondeSuperieure(Duration duree) {
        if (duree.compareTo(Duration.ofDays(36_500)) > 0) {
            return duree;
        }
        return Duration.ofMillis(Math.ceilDiv(duree.toNanos(), 1_000_000L));
    }
}
