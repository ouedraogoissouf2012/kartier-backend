package com.kartier.domain.exception;

import java.time.Duration;
import java.util.Objects;

/**
 * Une position a déjà été reçue pour cette demande il y a moins que l'intervalle minimal entre deux positions (#11).
 * Traduite en 429, avec l'attente restante dans l'en-tête {@code Retry-After}.
 */
public class PublicationTropFrequenteException extends RefusMetierException {

    private final Duration attente;

    /**
     * @param intervalleMinimal intervalle minimal entre deux positions d'une même demande
     * @param attente           temps restant avant qu'une nouvelle position soit acceptée
     */
    public PublicationTropFrequenteException(Duration intervalleMinimal, Duration attente) {
        super(CodeRefus.PUBLICATION_TROP_FREQUENTE, "Une position a déjà été reçue pour cette demande il y a moins de " + intervalleMinimal.toSeconds()
            + " s : réessayez dans quelques instants");
        this.attente = Objects.requireNonNull(attente, "attente");
    }

    /** Temps restant avant qu'une nouvelle position de cette demande soit acceptée. */
    public Duration getAttente() {
        return attente;
    }
}
