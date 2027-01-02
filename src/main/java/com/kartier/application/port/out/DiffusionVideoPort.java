package com.kartier.application.port.out;

import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.SignalVideo;

import java.util.UUID;

/**
 * Diffusion en temps réel aux deux participants d'une session de consultation vidéo (#40). La diffusion a lieu
 * <b>après la validation</b> de la transaction du use case appelant, et jamais si elle est annulée : on ne diffuse ni
 * un signal ni une transition qui ne seraient pas enregistrés (même règle que {@link DiffuserPositionPort}, #11).
 */
public interface DiffusionVideoPort {

    /**
     * Relaie un signal de négociation à l'autre participant. {@code emetteurId} accompagne le signal : les deux
     * participants étant abonnés à la même destination, chacun reçoit aussi ses propres signaux et les ignore.
     */
    void diffuserSignal(SessionVideo session, UUID emetteurId, SignalVideo signal);

    /** Annonce le nouvel état de la session : l'autre participant apprend qu'elle a été rejointe, déclinée ou close. */
    void diffuserEtat(SessionVideo session);
}
