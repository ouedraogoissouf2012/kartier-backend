package com.kartier.domain.model.sequestre;

import com.kartier.domain.model.litige.Repartition;

import java.util.Set;

/**
 * Cycle de vie d'un séquestre (#5). Les quatre statuts de l'issue (PENDING, HELD, RELEASED, REFUNDED), plus deux que
 * l'issue ne pouvait pas prévoir (ADR 0005) : SPLIT pour une décision de litige partagée (#9), CANCELLED pour une demande
 * annulée avant tout paiement.
 *
 * <ul>
 *   <li>{@link #PENDING} : devis accepté, <b>aucun fonds reçu</b> ; le paiement est attendu ;</li>
 *   <li>{@link #HELD} : le prestataire de paiement a confirmé l'encaissement (#4) ; Kartier détient les fonds ;</li>
 *   <li>{@link #RELEASED}, {@link #REFUNDED}, {@link #SPLIT} : les fonds sont attribués (au prestataire, au client, ou
 *       aux deux), définitivement ; leur règlement est ensuite transmis au prestataire de paiement
 *       ({@link StatutReglement}) ;</li>
 *   <li>{@link #CANCELLED} : demande annulée avant tout paiement ; plus aucun paiement attendu. Un paiement arrivé
 *       quand même (course entre le paiement et l'annulation) est enregistré et aussitôt à rembourser.</li>
 * </ul>
 * Toutes les transitions sont dans {@link #suivantsPossibles()} : {@code StatutSequestreTest} vérifie les 36 couples.
 * Liste des statuts à garder alignée sur la contrainte {@code ck_transactions_statut} (V23).
 */
public enum StatutSequestre {
    PENDING,
    HELD,
    RELEASED,
    REFUNDED,
    SPLIT,
    CANCELLED;

    /** Libellé présentable dans un message à l'utilisateur (#28) : « fonds déjà réglés (fonds libérés) ». */
    public String libelle() {
        return switch (this) {
            case PENDING -> "en attente de paiement";
            case HELD -> "fonds détenus";
            case RELEASED -> "fonds libérés";
            case REFUNDED -> "fonds remboursés";
            case SPLIT -> "fonds partagés";
            case CANCELLED -> "annulé";
        };
    }

    /** Statuts atteignables depuis celui-ci. Un statut réglé est définitif. */
    public Set<StatutSequestre> suivantsPossibles() {
        return switch (this) {
            case PENDING -> Set.of(HELD, CANCELLED);
            case CANCELLED -> Set.of(REFUNDED);
            case HELD -> Set.of(RELEASED, REFUNDED, SPLIT);
            case RELEASED, REFUNDED, SPLIT -> Set.of();
        };
    }

    /** Fonds attribués définitivement : un ordre de règlement existe, à transmettre au prestataire de paiement. */
    public boolean estRegle() {
        return switch (this) {
            case RELEASED, REFUNDED, SPLIT -> true;
            case PENDING, HELD, CANCELLED -> false;
        };
    }

    /**
     * Statut d'un règlement selon les montants réellement attribués : tout au prestataire (RELEASED), tout au client
     * (REFUNDED), ou une part à chacun (SPLIT). Une décision « partagée » dont la part du prestataire s'arrondit à zéro
     * franc est un remboursement.
     *
     * @throws IllegalArgumentException si la répartition ne porte sur aucun franc
     */
    public static StatutSequestre pour(Repartition repartition) {
        boolean auPrestataire = repartition.partPrestataireXof() > 0;
        boolean auClient = repartition.partClientXof() > 0;
        if (!auPrestataire && !auClient) {
            throw new IllegalArgumentException("Répartition vide : aucun franc à régler");
        }
        if (auPrestataire && auClient) {
            return SPLIT;
        }
        return auPrestataire ? RELEASED : REFUNDED;
    }
}
