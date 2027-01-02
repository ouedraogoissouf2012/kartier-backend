package com.kartier.application.port.in;

import com.kartier.domain.model.video.SignalVideo;

import java.util.UUID;

/**
 * Relaie un signal de négociation WebRTC à l'autre participant d'une session ouverte (#40). Le serveur ne lit pas le
 * contenu du signal : il vérifie l'appartenance, l'état de la session et la taille, puis transmet tel quel.
 *
 * <p>Rien n'est enregistré : ni le signal, ni sa trace. Une offre SDP et des candidats ICE portent les adresses IP
 * des deux appareils (ADR 0019).
 */
public interface TransmettreSignalVideoUseCase {

    /** {@code emetteurId} est l'utilisateur authentifié (jeton) ; {@code sessionId} vient du chemin. */
    record Command(UUID sessionId, UUID emetteurId, SignalVideo signal) {}

    void execute(Command command);
}
