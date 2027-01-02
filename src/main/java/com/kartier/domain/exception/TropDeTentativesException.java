package com.kartier.domain.exception;

import java.time.Duration;
import java.util.Objects;

/**
 * Trop d'échecs de connexion pour une même adresse IP ou un même compte dans la fenêtre surveillée (#35).
 * Traduite en 429, avec l'attente restante dans l'en-tête {@code Retry-After}, comme
 * {@link PublicationTropFrequenteException}.
 *
 * <p>Le message ne dit ni quelle IP ni quel compte est bloqué, et ne révèle pas non plus si le compte existe :
 * la même réponse est renvoyée que l'adresse soit inscrite ou non, pour ne pas transformer la limitation en
 * oracle d'existence de comptes.
 */
public class TropDeTentativesException extends RefusMetierException {

    private final Duration attente;

    /**
     * @param maxTentatives nombre d'échecs toléré dans la fenêtre
     * @param attente       temps restant avant qu'une nouvelle tentative soit acceptée
     */
    public TropDeTentativesException(int maxTentatives, Duration attente) {
        super(CodeRefus.TROP_DE_TENTATIVES_CONNEXION, "Trop de tentatives de connexion échouées (" + maxTentatives
            + " au plus) : réessayez après le délai indiqué");
        this.attente = Objects.requireNonNull(attente, "attente");
    }

    /** Temps restant avant qu'une nouvelle tentative soit acceptée. */
    public Duration getAttente() {
        return attente;
    }
}
