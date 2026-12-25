package com.kartier.domain.model.trustscore;

/**
 * Les cinq métriques du Trust Score (#6) et leur poids nominal, en points de pourcentage (somme : 100).
 *
 * <p>Une métrique <em>comportementale</em> mesure l'activité du prestataire sur la plateforme ; elle n'est
 * retenue qu'à partir de {@link CalculTrustScore#OBSERVATIONS_MINIMALES} observations. La vérification
 * est un fait sur le compte, pas une activité : elle ne suffit jamais, seule, à produire un score.
 *
 * <p>L'ordre de déclaration est celui de la formule, et celui de la réponse de l'API.
 */
public enum MetriqueTrustScore {

    /** Note moyenne reçue, ramenée de [1, 5] à [0, 1]. */
    NOTE(30, true),

    /** Part des demandes clôturées (terminées ou annulées) qui ont été terminées. */
    COMPLETION(25, true),

    /** Rapidité de réponse aux demandes. Aucune source fiable aujourd'hui : toujours indisponible. */
    TEMPS_REPONSE(15, true),

    /** Compte vérifié par un administrateur (1) ou non (0). */
    VERIFICATION(15, false),

    /**
     * 1 − taux de litiges perdus (#9) : part perdue des litiges tranchés, sur les prestations dont l'issue est connue
     * ({@link BilanLitiges}). Un litige seulement ouvert, ou retiré, ne compte pas.
     */
    LITIGES(15, true);

    private final int poids;
    private final boolean comportementale;

    MetriqueTrustScore(int poids, boolean comportementale) {
        this.poids = poids;
        this.comportementale = comportementale;
    }

    /** Poids nominal, en points de pourcentage. */
    public int poids() {
        return poids;
    }

    /** {@code true} si la métrique mesure l'activité du prestataire (toutes, sauf la vérification). */
    public boolean estComportementale() {
        return comportementale;
    }
}
