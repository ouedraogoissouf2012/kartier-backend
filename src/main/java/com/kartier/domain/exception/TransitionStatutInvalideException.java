package com.kartier.domain.exception;

import com.kartier.domain.model.StatutDemande;

/**
 * La machine d'états d'une demande ne permet pas de passer de {@code depart} à {@code cible} (#21) : 409,
 * {@link CodeRefus#TRANSITION_STATUT_INVALIDE}. Le message est rédigé pour l'utilisateur, sans nom de statut technique
 * (#28) : « Une demande en cours ne peut pas être annulée », « Cette demande est annulée : son statut ne peut plus
 * changer ».
 */
public class TransitionStatutInvalideException extends ConflitException {

    private final StatutDemande depart;
    private final StatutDemande cible;

    public TransitionStatutInvalideException(StatutDemande depart, StatutDemande cible) {
        super(CodeRefus.TRANSITION_STATUT_INVALIDE, message(depart, cible));
        this.depart = depart;
        this.cible = cible;
    }

    public StatutDemande getDepart() {
        return depart;
    }

    /** Statut demandé ; {@code null} si la requête n'en désignait aucun. */
    public StatutDemande getCible() {
        return cible;
    }

    private static String message(StatutDemande depart, StatutDemande cible) {
        if (depart.suivantsPossibles().isEmpty()) {
            return "Cette demande est " + depart.libelle() + " : son statut ne peut plus changer";
        }
        if (cible == null) {
            return "Le nouveau statut de la demande est obligatoire";
        }
        if (cible == depart) {
            return "Cette demande est déjà " + depart.libelle();
        }
        return "Une demande " + depart.libelle() + " ne peut pas être " + participe(cible);
    }

    /** « Une demande ouverte ne peut pas être <i>terminée</i> » : ce que la transition fait de la demande. */
    private static String participe(StatutDemande cible) {
        return switch (cible) {
            case OUVERTE -> "rouverte";
            case EN_COURS -> "acceptée";
            case TERMINEE -> "terminée";
            case ANNULEE -> "annulée";
        };
    }
}
