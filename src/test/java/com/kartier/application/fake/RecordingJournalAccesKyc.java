package com.kartier.application.fake;

import com.kartier.application.port.out.JournalAccesKycPort;
import com.kartier.domain.model.kyc.StatutKyc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Implémentation de test de {@link JournalAccesKycPort} qui enregistre les entrées du journal d'audit. */
public class RecordingJournalAccesKyc implements JournalAccesKycPort {

    public record Consultation(UUID adminId, UUID prestataireId) {}

    public record Decision(UUID adminId, UUID prestataireId, StatutKyc decision) {}

    private final List<Consultation> consultations = new ArrayList<>();
    private final List<Decision> decisions = new ArrayList<>();

    @Override
    public void documentConsulte(UUID adminId, UUID prestataireId) {
        consultations.add(new Consultation(adminId, prestataireId));
    }

    @Override
    public void decisionPrise(UUID adminId, UUID prestataireId, StatutKyc decision) {
        decisions.add(new Decision(adminId, prestataireId, decision));
    }

    public List<Consultation> consultations() {
        return List.copyOf(consultations);
    }

    public List<Decision> decisions() {
        return List.copyOf(decisions);
    }
}
