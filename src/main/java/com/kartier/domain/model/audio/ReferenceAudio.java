package com.kartier.domain.model.audio;

import java.time.Duration;
import java.util.Objects;

/**
 * Ce qu'un message vocal garde de son fichier (#12) : la clé opaque attribuée par le stockage (jamais un chemin ni une
 * URL), le format réel et la durée mesurée, à la milliseconde supérieure.
 */
public record ReferenceAudio(String cle, FormatAudio format, Duration duree) {

    public ReferenceAudio {
        Objects.requireNonNull(cle, "cle");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(duree, "duree");
        if (cle.isBlank()) {
            throw new IllegalArgumentException("Clé de stockage vide");
        }
        if (duree.isZero() || duree.isNegative()) {
            throw new IllegalArgumentException("Durée d'un message vocal non positive : " + duree);
        }
        duree = Durees.alaMillisecondeSuperieure(duree);
    }

    /** Sans la clé : une référence journalisée ne désigne pas le fichier. */
    @Override
    public String toString() {
        return "ReferenceAudio[format=" + format + ", duree=" + duree + "]";
    }
}
