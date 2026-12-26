package com.kartier.domain.model;

import java.util.Set;

/**
 * Cycle de vie d'une demande (#21) : le prestataire accepte, refuse ou termine ; le client peut annuler
 * tant que la demande n'est pas acceptée. TERMINEE et ANNULEE sont définitifs.
 */
public enum StatutDemande {
    OUVERTE,
    EN_COURS,
    TERMINEE,
    ANNULEE;

    /** Libellé présentable dans un message à l'utilisateur (#28) : « une demande ouverte », « cette demande est annulée ». */
    public String libelle() {
        return switch (this) {
            case OUVERTE -> "ouverte";
            case EN_COURS -> "en cours";
            case TERMINEE -> "terminée";
            case ANNULEE -> "annulée";
        };
    }

    /** Statuts atteignables depuis celui-ci, quel que soit l'acteur. */
    public Set<StatutDemande> suivantsPossibles() {
        return switch (this) {
            case OUVERTE -> Set.of(EN_COURS, ANNULEE);
            case EN_COURS -> Set.of(TERMINEE);
            case TERMINEE, ANNULEE -> Set.of();
        };
    }

    /** Participants autorisés à faire passer une demande de ce statut à {@code cible} (vide si la transition n'existe pas). */
    public Set<ParticipantDemande> autorisesVers(StatutDemande cible) {
        if (cible == null || !suivantsPossibles().contains(cible)) {
            return Set.of();
        }
        return switch (cible) {
            case EN_COURS, TERMINEE -> Set.of(ParticipantDemande.PRESTATAIRE);
            case ANNULEE -> Set.of(ParticipantDemande.CLIENT, ParticipantDemande.PRESTATAIRE);
            case OUVERTE -> Set.of();
        };
    }
}
