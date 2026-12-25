package com.kartier.application.fake;

import com.kartier.application.port.out.DiffuserPositionPort;
import com.kartier.domain.model.PositionSuivi;

import java.util.ArrayList;
import java.util.List;

/** Implémentation de test de {@link DiffuserPositionPort} qui enregistre les diffusions demandées. */
public class RecordingDiffusionPosition implements DiffuserPositionPort {

    private final List<PositionSuivi> diffusees = new ArrayList<>();

    @Override
    public void diffuser(PositionSuivi position) {
        diffusees.add(position);
    }

    public List<PositionSuivi> diffusees() {
        return List.copyOf(diffusees);
    }
}
