package com.kartier.application.port.in;

import com.kartier.domain.model.audio.EnregistrementVocal;

import java.util.UUID;

/** Un participant écoute un message vocal de sa conversation (#12). */
public interface EcouterMessageVocalUseCase {

    /** {@code messageId} : le message vocal (jamais la clé du fichier) ; {@code lecteurId} : l'utilisateur du jeton. */
    record Query(UUID messageId, UUID lecteurId) {}

    EnregistrementVocal execute(Query query);
}
