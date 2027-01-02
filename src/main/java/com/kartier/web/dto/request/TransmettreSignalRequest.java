package com.kartier.web.dto.request;

import com.kartier.domain.model.video.SignalVideo;
import com.kartier.domain.model.video.TypeSignal;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Un signal de négociation WebRTC à relayer à l'autre participant (#40).
 *
 * <p>{@code contenu} est opaque : SDP ou candidat ICE, le serveur ne le lit pas. Il est borné ici comme dans le
 * domaine ({@link SignalVideo#CONTENU_LONGUEUR_MAX}) pour que le refus soit un 400 lisible plutôt qu'une erreur
 * technique, mais c'est le domaine qui fait foi.
 */
public record TransmettreSignalRequest(
    @NotNull(message = "Le type de signal est obligatoire")
    TypeSignal type,

    @NotBlank(message = "Le contenu du signal est obligatoire")
    @Size(max = SignalVideo.CONTENU_LONGUEUR_MAX,
        message = "Le contenu du signal dépasse " + SignalVideo.CONTENU_LONGUEUR_MAX + " caractères")
    String contenu
) {
    public SignalVideo versSignal() {
        return new SignalVideo(type, contenu);
    }
}
