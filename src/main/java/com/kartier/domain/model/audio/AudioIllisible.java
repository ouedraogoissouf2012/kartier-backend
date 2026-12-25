package com.kartier.domain.model.audio;

/**
 * Structure d'un fichier audio non conforme à son format, détectée par un mesureur. Interne au paquetage :
 * {@link FormatAudio#mesurer} la traduit en {@code MessageVocalInvalideException} en nommant le format.
 */
final class AudioIllisible extends RuntimeException {

    AudioIllisible(String cause) {
        super(cause);
    }
}
