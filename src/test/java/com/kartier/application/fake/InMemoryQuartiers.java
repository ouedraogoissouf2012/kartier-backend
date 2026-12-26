package com.kartier.application.fake;

import com.kartier.application.port.out.VerifierQuartierPort;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Quartiers connus, en mémoire ; garde les identifiants vérifiés, dans l'ordre. */
public class InMemoryQuartiers implements VerifierQuartierPort {

    private final Set<UUID> quartiers = new HashSet<>();
    private final List<UUID> verifications = new ArrayList<>();

    @Override
    public boolean existe(UUID quartierId) {
        verifications.add(quartierId);
        return quartiers.contains(quartierId);
    }

    public void ajouter(UUID quartierId) {
        quartiers.add(quartierId);
    }

    public List<UUID> verifications() {
        return List.copyOf(verifications);
    }
}
