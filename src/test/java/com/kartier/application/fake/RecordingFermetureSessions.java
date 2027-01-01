package com.kartier.application.fake;

import com.kartier.application.port.out.FermerSessionsTempsReelPort;
import com.kartier.domain.exception.RefusMetierException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Implémentation de test de {@link FermerSessionsTempsReelPort} qui enregistre les fermetures demandées (#29). */
public class RecordingFermetureSessions implements FermerSessionsTempsReelPort {

    /** Une fermeture demandée : l'utilisateur et le motif transmis à ses sessions. */
    public record Fermeture(UUID utilisateurId, RefusMetierException motif) {
    }

    private final List<Fermeture> fermetures = new ArrayList<>();

    @Override
    public void fermerSessions(UUID utilisateurId, RefusMetierException motif) {
        fermetures.add(new Fermeture(utilisateurId, motif));
    }

    public List<Fermeture> fermetures() {
        return List.copyOf(fermetures);
    }
}
