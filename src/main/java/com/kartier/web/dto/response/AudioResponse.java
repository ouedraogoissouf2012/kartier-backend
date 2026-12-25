package com.kartier.web.dto.response;

import com.kartier.domain.model.audio.FormatAudio;
import com.kartier.domain.model.audio.ReferenceAudio;

import java.util.UUID;

/**
 * L'enregistrement d'un message vocal tel qu'un client le voit (#12). {@code url} est le chemin relatif de l'API qui
 * le diffuse, à appeler avec le jeton du participant : ce n'est jamais une URL publique, et la clé du fichier n'y
 * figure pas (l'identifiant est celui du message).
 */
public record AudioResponse(
    long dureeMs,
    FormatAudio format,
    String typeMime,
    String url
) {
    /** Racine des messages vocaux : envoi ({@code POST}) et écoute ({@code GET /{id du message}}). */
    public static final String CHEMIN = "/api/v1/messages/audio";

    public static AudioResponse from(UUID messageId, ReferenceAudio audio) {
        return new AudioResponse(audio.duree().toMillis(), audio.format(), audio.format().typeMime(), CHEMIN + "/" + messageId);
    }
}
