package com.kartier.application.fake;

import com.kartier.application.port.out.DiffusionVideoPort;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.domain.model.video.SignalVideo;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Implémentation de test de {@link DiffusionVideoPort} qui enregistre les diffusions demandées (#40). Elle ne calcule
 * rien : l'adaptateur réel diffuse sur la destination de la session, sans choisir de destinataire.
 */
public class RecordingDiffusionVideo implements DiffusionVideoPort {

    /** Un signal relayé, tel que le use case l'a demandé. */
    public record SignalDiffuse(SessionVideo session, UUID emetteurId, SignalVideo signal) {}

    private final List<SignalDiffuse> signaux = new ArrayList<>();
    private final List<SessionVideo> etats = new ArrayList<>();

    @Override
    public void diffuserSignal(SessionVideo session, UUID emetteurId, SignalVideo signal) {
        signaux.add(new SignalDiffuse(session, emetteurId, signal));
    }

    @Override
    public void diffuserEtat(SessionVideo session) {
        etats.add(session);
    }

    public List<SignalDiffuse> signaux() {
        return List.copyOf(signaux);
    }

    public List<SessionVideo> etats() {
        return List.copyOf(etats);
    }
}
