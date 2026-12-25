package com.kartier.application.port.in;

import com.kartier.domain.model.Message;

import java.util.UUID;

/**
 * Un participant envoie un message vocal dans sa conversation (#12). Le format et la durée sont déterminés par le
 * serveur à partir du fichier ; aucune valeur annoncée par le client n'est transmise.
 */
public interface EnvoyerMessageVocalUseCase {

    /**
     * {@code auteurId} est l'utilisateur authentifié (jeton). {@code contenu} est l'octet près du fichier reçu : ni son
     * nom, ni le type qu'il annonce, ni une durée déclarée ne sont transmis.
     */
    record Command(UUID conversationId, UUID auteurId, byte[] contenu) {}

    Message execute(Command command);
}
