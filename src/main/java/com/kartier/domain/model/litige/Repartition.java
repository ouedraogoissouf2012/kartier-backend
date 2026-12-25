package com.kartier.domain.model.litige;

/**
 * Répartition d'un montant séquestré selon une décision de litige (#5, #9), en francs CFA entiers.
 *
 * @param partPrestataireXof ce qui revient au prestataire
 * @param partClientXof      ce qui est rendu au client
 */
public record Repartition(long partPrestataireXof, long partClientXof) {

    public Repartition {
        if (partPrestataireXof < 0 || partClientXof < 0) {
            throw new IllegalArgumentException("Part négative : prestataire " + partPrestataireXof + ", client " + partClientXof);
        }
    }
}
