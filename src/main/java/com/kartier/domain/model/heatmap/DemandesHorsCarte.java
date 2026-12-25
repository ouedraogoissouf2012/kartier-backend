package com.kartier.domain.model.heatmap;

/**
 * Demandes de la période qu'aucun quartier ne reçoit (#15) : sans latitude ou sans longitude, ou hors de toute zone de
 * quartier. Publiées pour que la carte ne se lise pas comme exhaustive : la couverture dépend du référentiel des
 * quartiers et de leurs rayons (ADR 0003).
 */
public record DemandesHorsCarte(long sansCoordonnees, long horsZone) {

    public static final DemandesHorsCarte AUCUNE = new DemandesHorsCarte(0, 0);

    public DemandesHorsCarte {
        if (sansCoordonnees < 0 || horsZone < 0) {
            throw new IllegalArgumentException("Compte négatif : " + sansCoordonnees + " sans coordonnées, " + horsZone + " hors zone");
        }
    }

    public long total() {
        return Math.addExact(sansCoordonnees, horsZone);
    }
}
