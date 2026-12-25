package com.kartier.domain.model.matching;

/**
 * Les quatre métriques du score de matching (#13) et leur poids, en points sur 100 (formule de l'issue :
 * {@code distance × 0,35 + trust_score × 0,25 + disponibilité × 0,20 + historique × 0,20}).
 *
 * <p>L'ordre de déclaration est celui de la formule, et celui du détail renvoyé par l'API.
 */
public enum MetriqueMatching {

    /** Proximité du prestataire : 1 au point de recherche, 0 au bord du rayon. */
    DISTANCE(35),

    /** Trust Score du prestataire (#6) ramené à [0, 1] ; valeur neutre 1/2 s'il n'est pas calculé. */
    TRUST_SCORE(25),

    /** Charge du prestataire : 1 sans demande en cours, puis 1 / (1 + demandes en cours). */
    DISPONIBILITE(20),

    /** Collaborations réussies entre le client qui cherche et ce prestataire : n / (n + 1). */
    HISTORIQUE(20);

    private final int poids;

    MetriqueMatching(int poids) {
        this.poids = poids;
    }

    /** Poids dans le score, en points sur 100. */
    public int poids() {
        return poids;
    }
}
