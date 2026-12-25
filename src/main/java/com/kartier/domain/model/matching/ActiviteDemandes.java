package com.kartier.domain.model.matching;

import com.kartier.domain.model.trustscore.BilanDemandes;

import java.util.Objects;

/**
 * Demandes d'un prestataire, tous clients confondus, lues en une seule agrégation pour la recherche classée (#13) :
 * le bilan des demandes clôturées (complétion du Trust Score, #6) et sa charge du moment.
 *
 * @param bilan   demandes terminées et annulées
 * @param enCours demandes au statut EN_COURS (acceptées, pas encore terminées)
 */
public record ActiviteDemandes(BilanDemandes bilan, long enCours) {

    /** Prestataire sans aucune demande. */
    public static final ActiviteDemandes AUCUNE = new ActiviteDemandes(new BilanDemandes(0, 0), 0);

    public ActiviteDemandes {
        Objects.requireNonNull(bilan, "bilan");
        if (enCours < 0) {
            throw new IllegalArgumentException("Nombre de demandes en cours négatif : " + enCours);
        }
    }
}
