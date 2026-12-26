package com.kartier.domain.exception;

import com.kartier.domain.model.audio.EnregistrementVocal;

/** Message vocal au-delà de {@link EnregistrementVocal#TAILLE_MAX_OCTETS} (#12), traduit en 413. */
public class MessageVocalTropVolumineuxException extends MessageVocalInvalideException {

    public MessageVocalTropVolumineuxException() {
        super(CodeRefus.MESSAGE_VOCAL_TROP_VOLUMINEUX, "Le message vocal dépasse la taille maximale de " + EnregistrementVocal.TAILLE_MAX_OCTETS / (1024 * 1024) + " Mo");
    }
}
