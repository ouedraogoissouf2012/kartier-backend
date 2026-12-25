package com.kartier.domain.model.heatmap;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Relevé de l'activité de tous les quartiers du référentiel sur une fenêtre (#15), chacun une fois, et des demandes
 * qu'aucun quartier ne reçoit.
 */
public record ActiviteQuartiers(List<ActiviteQuartier> quartiers, DemandesHorsCarte horsCarte) {

    public static final ActiviteQuartiers AUCUNE = new ActiviteQuartiers(List.of(), DemandesHorsCarte.AUCUNE);

    public ActiviteQuartiers {
        quartiers = List.copyOf(Objects.requireNonNull(quartiers, "quartiers"));
        Objects.requireNonNull(horsCarte, "horsCarte");
        Set<UUID> vus = new HashSet<>();
        for (ActiviteQuartier activite : quartiers) {
            if (!vus.add(activite.quartier().id())) {
                throw new IllegalArgumentException("Quartier relevé deux fois : " + activite.quartier().id());
            }
        }
    }
}
